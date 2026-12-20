#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <atomic>

#define LOG_TAG "RtlSdrJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Drop-in JNI bridge wrapping librtlsdr + libusb via an Android USB-OTG raw file descriptor.
// When compiled with -DHAVE_LIBRTLSDR and linked against librtlsdr.so / libusb-1.0.so,
// uncomment the rtl-sdr.h calls below to stream directly over bulk USB without rtl_tcp.
//
// Supported R820T2 / RTL-SDR Blog V3 tuner gains (tenths of dB):
static const int kR820tGains[] = {
    0, 9, 14, 27, 37, 77, 87, 125, 144, 157, 166, 197, 207, 229,
    254, 280, 297, 328, 338, 364, 372, 386, 402, 421, 434, 439, 445, 480, 496
};

static std::atomic<int> g_usb_fd{-1};
static std::atomic<uint32_t> g_center_freq_hz{145500000};
static std::atomic<uint32_t> g_sample_rate_hz{250000};
static std::atomic<int> g_tuner_gain_tenths_db{297};
static std::atomic<bool> g_manual_gain_enabled{true};

extern "C" {

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeOpenFd(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint fd,
        jint sampleRateHz,
        jlong centerFreqHz) {
    if (fd < 0) {
        LOGE("Invalid USB file descriptor: %d", fd);
        return -1;
    }
    g_usb_fd.store(fd);
    g_sample_rate_hz.store(static_cast<uint32_t>(sampleRateHz));
    g_center_freq_hz.store(static_cast<uint32_t>(centerFreqHz));
    g_manual_gain_enabled.store(true);

    // Real librtlsdr hook when linked:
    // rtlsdr_dev_t* dev = nullptr;
    // int r = rtlsdr_open_fd(&dev, fd);
    // if (r < 0) return r;
    // rtlsdr_set_tuner_gain_mode(dev, 1); // Force AGC OFF
    // rtlsdr_set_agc_mode(dev, 0);
    // rtlsdr_set_sample_rate(dev, sampleRateHz);
    // rtlsdr_set_center_freq(dev, (uint32_t)centerFreqHz);
    // rtlsdr_reset_buffer(dev);
    LOGI("nativeOpenFd registered fd=%d rate=%d freq=%lld (stub pending librtlsdr.so)",
         fd, sampleRateHz, static_cast<long long>(centerFreqHz));
    return -2; // -2 indicates JNI bridge loaded without linked librtlsdr.so -> use rtl_tcp
}

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeSetFrequency(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jlong freqHz) {
    g_center_freq_hz.store(static_cast<uint32_t>(freqHz));
    // rtlsdr_set_center_freq(dev, (uint32_t)freqHz);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeSetSampleRate(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint sampleRateHz) {
    g_sample_rate_hz.store(static_cast<uint32_t>(sampleRateHz));
    // rtlsdr_set_sample_rate(dev, (uint32_t)sampleRateHz);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeSetManualGainMode(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jboolean manual) {
    g_manual_gain_enabled.store(manual == JNI_TRUE);
    // rtlsdr_set_tuner_gain_mode(dev, manual ? 1 : 0);
    // rtlsdr_set_agc_mode(dev, 0);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeSetTunerGain(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint gainTenthsDb) {
    g_tuner_gain_tenths_db.store(gainTenthsDb);
    // rtlsdr_set_tuner_gain(dev, gainTenthsDb);
    return 0;
}

JNIEXPORT jintArray JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeGetTunerGains(
        JNIEnv* env,
        jobject /* thiz */) {
    const jsize count = static_cast<jsize>(sizeof(kR820tGains) / sizeof(kR820tGains[0]));
    jintArray result = env->NewIntArray(count);
    if (result != nullptr) {
        env->SetIntArrayRegion(result, 0, count, kR820tGains);
    }
    return result;
}

JNIEXPORT jint JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeReadSync(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jbyteArray /* buffer */,
        jint /* length */) {
    // rtlsdr_read_sync(dev, ptr, length, &n_read);
    return -1; // No linked librtlsdr.so in container build
}

JNIEXPORT void JNICALL
Java_com_example_sdr_RtlSdrNativeBridge_nativeClose(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    g_usb_fd.store(-1);
    // rtlsdr_close(dev);
    LOGI("nativeClose completed");
}

} // extern "C"
