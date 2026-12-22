// 端侧 Gemma 推理：llama.cpp 的极简 JNI 封装，只做"加载 → 生成 → 卸载"。
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "ShiyiLlm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_mutex;
llama_model * g_model = nullptr;
llama_context * g_ctx = nullptr;
const llama_vocab * g_vocab = nullptr;
llama_batch_ext * g_batch = nullptr;
int32_t g_n_ctx = 2048;
int32_t g_n_batch = 256;
std::atomic<bool> g_cancel{false};
std::atomic<bool> g_ready{false};
std::once_flag g_backend_once;

std::mutex g_log_mutex;
std::string g_last_log;

const char * kStopMarkers[] = {"<end_of_turn>", "<eos>", "<start_of_turn>"};

void trim_inplace(std::string & s) {
    while (!s.empty() && (s.back() == '\n' || s.back() == '\r' || s.back() == ' ')) s.pop_back();
    size_t start = 0;
    while (start < s.size() && (s[start] == '\n' || s[start] == '\r' || s[start] == ' ')) start++;
    if (start > 0) s.erase(0, start);
}

void log_callback(ggml_log_level level, const char * text, void * /*user_data*/) {
    if (text == nullptr) return;
    if (level >= GGML_LOG_LEVEL_WARN) {
        {
            std::lock_guard<std::mutex> lock(g_log_mutex);
            g_last_log = text;
            trim_inplace(g_last_log);
        }
        LOGE("%s", text);
    } else {
        LOGI("%s", text);
    }
}

std::string take_last_log() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    std::string result = g_last_log;
    g_last_log.clear();
    return result;
}

void ensure_backend() {
    std::call_once(g_backend_once, [] {
        llama_log_set(log_callback, nullptr);
        llama_backend_init();
    });
}

void release_locked() {
    g_ready.store(false);
    if (g_batch != nullptr) {
        llama_batch_ext_free(g_batch);
        g_batch = nullptr;
    }
    if (g_ctx != nullptr) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_vocab = nullptr;
}

// 返回完整的 UTF-8 前缀长度，避免把多字节汉字截成两半推给界面。
size_t utf8_complete_len(const std::string & text) {
    const size_t n = text.size();
    for (size_t back = 1; back <= 3 && back <= n; ++back) {
        const unsigned char c = static_cast<unsigned char>(text[n - back]);
        if ((c & 0xC0) == 0x80) continue;
        size_t need = 1;
        if ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        if (need <= back) return n;
        return n - back;
    }
    return n;
}

// 去掉结尾残缺的停止符（例如只生成了 "<end_of"），避免闪烁。
size_t visible_len(const std::string & text) {
    size_t end = text.size();
    for (const char * marker : kStopMarkers) {
        const size_t marker_len = std::strlen(marker);
        const size_t full = text.find(marker);
        if (full != std::string::npos && full < end) end = full;
        for (size_t k = 1; k < marker_len && k <= text.size(); ++k) {
            if (text.compare(text.size() - k, k, marker, k) == 0) {
                if (text.size() - k < end) end = text.size() - k;
                break;
            }
        }
    }
    return end;
}

int32_t eval_chunk(const llama_token * tokens, size_t n_tokens, llama_pos pos0, bool logits_last) {
    llama_batch_ext_clear(g_batch);
    for (size_t i = 0; i < n_tokens; ++i) {
        const int32_t idx = llama_batch_ext_add_token(g_batch, 0, tokens[i]);
        if (idx < 0) return -1;
        llama_pos pos = pos0 + static_cast<llama_pos>(i);
        llama_batch_ext_set_pos(g_batch, idx, &pos);
        llama_batch_ext_set_output_logits(g_batch, idx, logits_last && (i + 1 == n_tokens));
    }
    return llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, g_batch);
}

llama_token sample_token(llama_sampler * sampler) {
    return llama_sampler_sample(sampler, g_ctx, -1);
}

jstring to_jstring(JNIEnv * env, const std::string & text);
jstring to_jstring(JNIEnv * env, const char * text);

void call_sink(JNIEnv * env, jobject sink, jmethodID method, const std::string & text) {
    if (sink == nullptr || method == nullptr || text.empty()) return;
    jstring chunk = to_jstring(env, text.c_str());
    if (chunk == nullptr) {
        env->ExceptionClear();
        g_cancel.store(true);
        return;
    }
    env->CallVoidMethod(sink, method, chunk);
    env->DeleteLocalRef(chunk);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        g_cancel.store(true);
    }
}

// JNI 的 NewStringUTF 只接受 modified UTF-8，直接用标准 UTF-8（含 emoji）会乱码，
// 统一走 new String(bytes, "UTF-8")。
jstring to_jstring(JNIEnv * env, const std::string & text) {
    jclass string_class = env->FindClass("java/lang/String");
    if (string_class == nullptr) {
        env->ExceptionClear();
        return env->NewStringUTF("");
    }
    jbyteArray bytes = env->NewByteArray(static_cast<jsize>(text.size()));
    if (bytes == nullptr) {
        env->ExceptionClear();
        env->DeleteLocalRef(string_class);
        return env->NewStringUTF("");
    }
    env->SetByteArrayRegion(
            bytes, 0, static_cast<jsize>(text.size()),
            reinterpret_cast<const jbyte *>(text.data()));
    jmethodID ctor = env->GetMethodID(string_class, "<init>", "([BLjava/lang/String;)V");
    jstring charset = env->NewStringUTF("UTF-8");
    jstring result = nullptr;
    if (ctor != nullptr && charset != nullptr) {
        result = static_cast<jstring>(env->NewObject(string_class, ctor, bytes, charset));
    }
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(string_class);
    return result != nullptr ? result : env->NewStringUTF("");
}

jstring to_jstring(JNIEnv * env, const char * text) {
    return to_jstring(env, std::string(text == nullptr ? "" : text));
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_version(JNIEnv * env, jobject /*thiz*/) {
    return to_jstring(env, llama_version());
}

JNIEXPORT jboolean JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_isLoaded(JNIEnv * /*env*/, jobject /*thiz*/) {
    // 不取锁：生成期间持有锁，这里只读原子标志，避免卡住界面线程
    return g_ready.load() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_load(
        JNIEnv * env, jobject /*thiz*/, jstring j_path, jint n_ctx, jint n_threads) {
    const char * path_chars = env->GetStringUTFChars(j_path, nullptr);
    if (path_chars == nullptr) return to_jstring(env, "模型路径读取失败");
    std::string path(path_chars);
    env->ReleaseStringUTFChars(j_path, path_chars);

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model != nullptr) {
        release_locked();  // 换模型前先释放旧模型，避免内存翻倍
    }
    ensure_backend();
    take_last_log();

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;
    model_params.use_extra_bufts = false;

    llama_model * model = llama_model_load_from_file(path.c_str(), model_params);
    if (model == nullptr) {
        std::string detail = take_last_log();
        release_locked();
        return to_jstring(env, 
                detail.empty() ? "模型加载失败：文件不完整或不是 GGUF 格式" : detail.c_str());
    }

    const int32_t ctx_size = n_ctx > 512 ? n_ctx : 2048;
    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = static_cast<uint32_t>(ctx_size);
    ctx_params.n_batch = static_cast<uint32_t>(g_n_batch);
    ctx_params.n_ubatch = 128;
    ctx_params.n_threads = n_threads > 0 ? n_threads : 4;
    ctx_params.n_threads_batch = ctx_params.n_threads;
    ctx_params.no_perf = true;

    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (ctx == nullptr) {
        std::string detail = take_last_log();
        llama_model_free(model);
        return to_jstring(env, 
                detail.empty() ? "模型初始化失败：可用内存不足" : detail.c_str());
    }

    g_model = model;
    g_ctx = ctx;
    g_vocab = llama_model_get_vocab(model);
    g_n_ctx = ctx_size;
    g_batch = llama_batch_ext_init(ctx);
    if (g_batch == nullptr) {
        release_locked();
        return to_jstring(env, "模型上下文创建失败");
    }
    g_ready.store(true);
    LOGI("model loaded: %s, n_ctx=%d, threads=%d", path.c_str(), ctx_size, (int) ctx_params.n_threads);
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_unload(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    release_locked();
}

JNIEXPORT void JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_cancel(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel.store(true);
}

JNIEXPORT jstring JNICALL
Java_com_smartwardrobe_app_data_LlamaNative_generate(
        JNIEnv * env, jobject /*thiz*/, jstring j_prompt, jint max_tokens,
        jfloat temperature, jint top_k, jfloat top_p, jobject sink) {
    const char * prompt_chars = env->GetStringUTFChars(j_prompt, nullptr);
    if (prompt_chars == nullptr) return to_jstring(env, "");
    std::string prompt(prompt_chars);
    env->ReleaseStringUTFChars(j_prompt, prompt_chars);

    jmethodID sink_method = nullptr;
    if (sink != nullptr) {
        jclass sink_class = env->GetObjectClass(sink);
        sink_method = env->GetMethodID(sink_class, "onToken", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(sink_class);
        if (sink_method == nullptr) {
            env->ExceptionClear();
            sink = nullptr;
        }
    }

    g_cancel.store(false);
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr || g_vocab == nullptr || g_batch == nullptr) {
        return to_jstring(env, "");
    }

    llama_memory_clear(llama_get_memory(g_ctx), true);

    // 分词：多留 1 个 token 给 BOS
    int32_t n_prompt = -llama_tokenize(
            g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            nullptr, 0, true, true);
    if (n_prompt <= 0) {
        n_prompt = -llama_tokenize(
                g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                nullptr, 0, false, true);
    }
    if (n_prompt <= 0) {
        return to_jstring(env, "");
    }
    std::vector<llama_token> tokens(static_cast<size_t>(n_prompt));
    int32_t got = llama_tokenize(
            g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            tokens.data(), n_prompt, true, true);
    if (got <= 0) {
        got = llama_tokenize(
                g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                tokens.data(), n_prompt, false, true);
    }
    if (got <= 0) {
        return to_jstring(env, "");
    }
    tokens.resize(static_cast<size_t>(got));

    const int32_t budget = g_n_ctx - std::max(64, static_cast<int>(max_tokens) + 16);
    if (static_cast<int32_t>(tokens.size()) > budget && budget > 64) {
        // 超长时保留开头（系统提示）与结尾（具体指令），丢掉中间部分衣橱明细
        const size_t head = static_cast<size_t>(budget) / 3;
        const size_t tail = static_cast<size_t>(budget) - head;
        std::vector<llama_token> cut;
        cut.reserve(static_cast<size_t>(budget));
        cut.insert(cut.end(), tokens.begin(), tokens.begin() + static_cast<long>(head));
        cut.insert(cut.end(), tokens.end() - static_cast<long>(tail), tokens.end());
        tokens.swap(cut);
    }

    const int32_t n_prompt_final = static_cast<int32_t>(tokens.size());
    llama_pos n_past = 0;
    for (int32_t offset = 0; offset < n_prompt_final; offset += g_n_batch) {
        if (g_cancel.load()) break;
        const int32_t count = std::min(g_n_batch, n_prompt_final - offset);
        const bool last_chunk = (offset + count) >= n_prompt_final;
        const int32_t rc = eval_chunk(tokens.data() + offset, static_cast<size_t>(count), n_past, last_chunk);
        if (rc < 0) {
            LOGE("prompt decode failed: %d", rc);
            return to_jstring(env, "");
        }
        n_past += count;
    }

    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(top_k > 0 ? top_k : 40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(top_p > 0.f ? top_p : 0.95f, 1));
    llama_sampler_chain_add(
            sampler, llama_sampler_init_temp(temperature > 0.f ? temperature : 0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string raw;
    size_t emitted = 0;
    std::string pending;
    const int32_t limit = max_tokens > 0 ? max_tokens : 256;

    for (int32_t i = 0; i < limit; ++i) {
        if (g_cancel.load()) break;
        const llama_token id = sample_token(sampler);
        if (llama_vocab_is_eog(g_vocab, id)) break;
        llama_sampler_accept(sampler, id);

        char buf[256];
        int32_t piece_len = llama_token_to_piece(g_vocab, id, buf, sizeof(buf), 0, false);
        if (piece_len < 0) {
            std::vector<char> bigger(static_cast<size_t>(-piece_len) + 1);
            piece_len = llama_token_to_piece(
                    g_vocab, id, bigger.data(), static_cast<int32_t>(bigger.size()), 0, false);
            if (piece_len > 0) pending.append(bigger.data(), static_cast<size_t>(piece_len));
        } else if (piece_len > 0) {
            pending.append(buf, static_cast<size_t>(piece_len));
        }

        const size_t safe = utf8_complete_len(pending);
        if (safe > 0) {
            raw.append(pending, 0, safe);
            pending.erase(0, safe);
        }
        if (raw.find("<end_of_turn>") != std::string::npos ||
            raw.find("<start_of_turn>") != std::string::npos) {
            break;
        }

        if (sink != nullptr) {
            const size_t show = visible_len(raw);
            if (show > emitted) {
                call_sink(env, sink, sink_method, raw.substr(emitted, show - emitted));
                emitted = show;
            }
        }

        const int32_t rc = eval_chunk(&id, 1, n_past, true);
        if (rc < 0) {
            LOGE("step decode failed: %d", rc);
            break;
        }
        n_past += 1;
    }

    llama_sampler_free(sampler);

    const size_t show = visible_len(raw);
    std::string result = raw.substr(0, show);
    trim_inplace(result);
    return to_jstring(env, result.c_str());
}

}  // extern "C"
