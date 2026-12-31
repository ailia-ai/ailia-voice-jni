package axip.ailia_voice
import java.io.Closeable

/**
 * Text to speech (TTS) library.
 *
 * This class provides speech synthesis (Tacotron2, GPT-SoVITS and Qwen3-TTS) via the
 * ailia Voice native library.
 *
 * @constructor Creates an ailia Voice instance.
 * @param envId Environment ID of ailia (-1 to select automatically).
 * @param numThread Number of threads (0 to select automatically).
 * @param memoryMode Memory mode of ailia.
 * @param flags OR of the AILIA_VOICE_FLAG_* constants.
 */
class AiliaVoice(
    envId: Int = -1, // Ailia.ENVIRONMENT_ID_AUTO
    numThread: Int = 0, // Ailia.MULTITHREAD_AUTO
    memoryMode: Int = 11, // Ailia.MEMORY_REDUCE_CONSTANT or MEMORY_REDUCE_CONSTANT_WITH_INPUT_INITIALIZER or MEMORY_REUSE_INTERSTAGE,
    flags: Int = AILIA_VOICE_FLAG_NONE,) : Closeable
{
    /**
     * Synthesized audio.
     *
     * @property samplingRate Sampling rate (Hz).
     * @property channels Number of channels.
     * @property data PCM data (interleaved if multi channel).
     */
    data class AudioData(
        val samplingRate: Int,
        val channels: Int,
        val data: FloatArray
    )

    /**
     * Constants of ailia Voice.
     *
     * AILIA_VOICE_DICTIONARY_TYPE_* defines the dictionary type,
     * AILIA_VOICE_MODEL_TYPE_* defines the model type,
     * AILIA_VOICE_CLEANER_TYPE_* defines the text cleaner type,
     * and AILIA_VOICE_G2P_TYPE_* defines the G2P type.
     */
    companion object {
        /**
         * Status codes of ailia Voice. The ones shared with ailia SDK have the same values as its AILIA_STATUS_*; any
         * other status of ailia SDK, ailia Audio or ailia Tokenizer is returned as [AILIA_VOICE_STATUS_OTHER_ERROR].
         */
        const val AILIA_VOICE_STATUS_SUCCESS = 0
        const val AILIA_VOICE_STATUS_INVALID_ARGUMENT = -1
        const val AILIA_VOICE_STATUS_ERROR_FILE_API = -2
        const val AILIA_VOICE_STATUS_INVALID_VERSION = -3
        const val AILIA_VOICE_STATUS_BROKEN = -4
        const val AILIA_VOICE_STATUS_MEMORY_INSUFFICIENT = -5
        const val AILIA_VOICE_STATUS_THREAD_ERROR = -6
        const val AILIA_VOICE_STATUS_INVALID_STATE = -7
        const val AILIA_VOICE_STATUS_UNSUPPORTED_NET = -9
        const val AILIA_VOICE_STATUS_GPU_UNSUPPORTED_LAYER = -13
        const val AILIA_VOICE_STATUS_GPU_ERROR = -14
        const val AILIA_VOICE_STATUS_UNIMPLEMENTED = -15
        const val AILIA_VOICE_STATUS_LICENSE_NOT_FOUND = -20
        const val AILIA_VOICE_STATUS_LICENSE_BROKEN = -21
        const val AILIA_VOICE_STATUS_LICENSE_EXPIRED = -22
        /** Status code of success. */
        @Deprecated("Use AILIA_VOICE_STATUS_SUCCESS", ReplaceWith("AILIA_VOICE_STATUS_SUCCESS"))
        const val AILIA_STATUS_SUCCESS = AILIA_VOICE_STATUS_SUCCESS
        /**
         * Qwen3-TTS reached the generation limit ([setMaxNewTokens]) without generating the end of the sentence (EOS);
         * the audio is likely garbled. [synthesizeVoice] throws [AiliaVoiceException] with it after the retries of
         * [setMaxRetryCount], without returning the audio. Streaming does not generate again: see
         * [StreamingAudioData.eosNotReached].
         */
        const val AILIA_VOICE_STATUS_EOS_NOT_REACHED = -23
        /** Other error; the original status of ailia SDK and the others is in the error detail. */
        const val AILIA_VOICE_STATUS_OTHER_ERROR = -128

        /** Use the default inference path. */
        const val AILIA_VOICE_QUANTIZATION_NONE = 0
        /** Enable INT8 inference for GPT-SoVITS V2 Pro and Qwen3-TTS (0.6B and 1.7B) ONNX models. */
        const val AILIA_VOICE_QUANTIZATION_INT8 = 1

        /** Default flag (no option). */
        const val AILIA_VOICE_FLAG_NONE = 0

        /** Dictionary for OpenJTalk (Japanese). */
        const val AILIA_VOICE_DICTIONARY_TYPE_OPEN_JTALK = 0
        /** Dictionary for G2P English. */
        const val AILIA_VOICE_DICTIONARY_TYPE_G2P_EN = 1
        /** Dictionary for G2P Chinese. */
        const val AILIA_VOICE_DICTIONARY_TYPE_G2P_CN = 2
        /** Dictionary for G2PW (Chinese polyphonic characters). */
        const val AILIA_VOICE_DICTIONARY_TYPE_G2PW = 3

        /** Tacotron2 model. */
        const val AILIA_VOICE_MODEL_TYPE_TACOTRON2 = 0
        /** GPT-SoVITS V1 model. */
        const val AILIA_VOICE_MODEL_TYPE_GPT_SOVITS = 1
        /** GPT-SoVITS V2 model. */
        const val AILIA_VOICE_MODEL_TYPE_GPT_SOVITS_V2 = 2
        /** GPT-SoVITS V3 model. */
        const val AILIA_VOICE_MODEL_TYPE_GPT_SOVITS_V3 = 3
        /** GPT-SoVITS V2 Pro model. */
        const val AILIA_VOICE_MODEL_TYPE_GPT_SOVITS_V2_PRO = 4
        /** Qwen3-TTS model. */
        const val AILIA_VOICE_MODEL_TYPE_QWEN3_TTS = 5
        /** Output sampling rate of Qwen3-TTS (Hz). */
        const val QWEN3_TTS_SAMPLING_RATE = 24000

        /** Basic text cleaner. */
        const val AILIA_VOICE_CLEANER_TYPE_BASIC = 0
        /** Text cleaner for English. */
        const val AILIA_VOICE_CLEANER_TYPE_ENGLISH = 1

        /** G2P for English of GPT-SoVITS. */
        const val AILIA_VOICE_G2P_TYPE_GPT_SOVITS_EN = 1
        /** G2P for Japanese of GPT-SoVITS. */
        const val AILIA_VOICE_G2P_TYPE_GPT_SOVITS_JA = 2
        /** G2P for Chinese of GPT-SoVITS. */
        const val AILIA_VOICE_G2P_TYPE_GPT_SOVITS_ZH = 3

        init {
            System.loadLibrary("ailia_voice")
            System.loadLibrary("ailia") // requirements from another repository
            System.loadLibrary("ailia_audio") // requirements from another repository
            System.loadLibrary("ailia_tokenizer") // requirements from another repository
        }

        /**
         * Selects model files before opening a voice. Returns a MediaTek SoC
         * such as mt6991 when detected, otherwise queries QNN.
         * @throws AiliaVoiceException If detection fails.
         */
        @JvmStatic
        fun getModelName(): String {
            val name = arrayOfNulls<String>(1)
            val status = nativeGetModelName(name)
            if (status != AILIA_VOICE_STATUS_SUCCESS) {
                throw AiliaVoiceException("ailiaVoiceGetModelName failed $status", status)
            }
            return name[0] ?: throw AiliaVoiceException(
                "ailiaVoiceGetModelName returned no SoC selector", AILIA_VOICE_STATUS_OTHER_ERROR)
        }

        @JvmStatic
        private external fun nativeGetModelName(name: Array<String?>): Int
    }

    private var voice: Long = 0

    init {
        voice = create(envId, numThread, memoryMode, flags)
    }

    /**
     * Sets a user dictionary file.
     *
     * The user dictionary is in MeCab format. Call before [openDictionaryFile].
     *
     * @param path Path to the user dictionary file.
     * @param dictionaryType Type of the dictionary, one of the AILIA_VOICE_DICTIONARY_TYPE_* constants.
     */
    fun setUserDictionaryFile(path: String, dictionaryType: Int = AILIA_VOICE_DICTIONARY_TYPE_OPEN_JTALK) {
        check(setUserDictionaryFile(voice, path, dictionaryType))
    }

    /**
     * Exception thrown when an ailia Voice API call fails.
     *
     * @property status Status code of the call, such as [AILIA_VOICE_STATUS_EOS_NOT_REACHED].
     */
    class AiliaVoiceException(message: String, val status: Int = 0) : Exception(message)

    private fun check(status : Int) {
        if (status != 0){
            throw AiliaVoiceException("ailia Voice Failed $status ${getErrorDetail()}", status)
        }
    }

    /**
     * Opens a dictionary.
     *
     * @param path Path to the dictionary folder.
     * @param dictionaryType Type of the dictionary, one of the AILIA_VOICE_DICTIONARY_TYPE_* constants.
     */
    fun openDictionaryFile(path: String, dictionaryType: Int = AILIA_VOICE_DICTIONARY_TYPE_OPEN_JTALK) {
        check(openDictionaryFile(voice, path, dictionaryType))
    }

    /**
     * Opens a model.
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the onnx file.
     * @param decoder2 Path to the onnx file.
     * @param wave Path to the onnx file.
     * @param ssl Path to the onnx file.
     * @param modelType Type of the model, one of the AILIA_VOICE_MODEL_TYPE_* constants.
     * @param cleanerType Type of the text cleaner, one of the AILIA_VOICE_CLEANER_TYPE_* constants.
     */
    fun openModelFile(encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String,
                     modelType: Int = AILIA_VOICE_MODEL_TYPE_TACOTRON2,
                     cleanerType: Int = AILIA_VOICE_CLEANER_TYPE_BASIC) {
        check(openModelFile(voice, encoder, decoder1, decoder2, wave, ssl, modelType, cleanerType))
    }

    /**
     * Opens a Tacotron2 model.
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the onnx file.
     * @param decoder2 Path to the onnx file.
     * @param wave Path to the onnx file.
     * @param cleanerType Type of the text cleaner, one of the AILIA_VOICE_CLEANER_TYPE_* constants.
     */
    fun openTacotron2ModelFile(encoder: String, decoder1: String, decoder2: String, wave: String,
                              cleanerType: Int) {
        check(openTacotron2ModelFile(voice, encoder, decoder1, decoder2, wave, cleanerType))
    }

    /**
     * Opens a GPT-SoVITS V1 model.
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the onnx file.
     * @param decoder2 Path to the onnx file.
     * @param wave Path to the onnx file.
     * @param ssl Path to the onnx file.
     */
    fun openGPTSoVITSV1ModelFile(encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String) {
        check(openGPTSoVITSV1ModelFile(voice, encoder, decoder1, decoder2, wave, ssl))
    }

    /**
     * Opens a GPT-SoVITS V2 model.
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the onnx file.
     * @param decoder2 Path to the onnx file.
     * @param wave Path to the onnx file.
     * @param ssl Path to the onnx file.
     * @param chineseBert Path to the chinese-roberta.onnx file, or null to disable Chinese BERT.
     * @param vocab Path to the vocab.txt file, or null to disable Chinese BERT.
     */
    fun openGPTSoVITSV2ModelFile(encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String,
                                  chineseBert: String? = null, vocab: String? = null) {
        check(openGPTSoVITSV2ModelFile(voice, encoder, decoder1, decoder2, wave, ssl, chineseBert, vocab))
    }

    /**
     * Opens a GPT-SoVITS V3 model.
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the onnx file.
     * @param decoder2 Path to the onnx file.
     * @param ssl Path to the onnx file.
     * @param vq Path to the onnx file.
     * @param cfm Path to the onnx file.
     * @param bigvgan Path to the onnx file.
     * @param chineseBert Path to the chinese-roberta.onnx file, or null to disable Chinese BERT.
     * @param vocab Path to the vocab.txt file, or null to disable Chinese BERT.
     */
    fun openGPTSoVITSV3ModelFile(encoder: String, decoder1: String, decoder2: String, ssl: String, vq: String, cfm: String, bigvgan: String,
                                  chineseBert: String? = null, vocab: String? = null) {
        check(openGPTSoVITSV3ModelFile(voice, encoder, decoder1, decoder2, ssl, vq, cfm, bigvgan, chineseBert, vocab))
    }

    /**
     * Opens a GPT-SoVITS V2 Pro model.
     * Use vits_ge.onnx or a .qnn or .neuron package
     * for reference export and restore.
     * Pass null for both decoders to export reference data,
     * or for both ssl and sv to synthesize with [setReferenceData].
     *
     * @param encoder Path to the onnx file.
     * @param decoder1 Path to the first decoder ONNX file or a .neuron or .qnn package.
     * @param decoder2 Pass null for .neuron or .qnn, or the step decoder path for ONNX.
     * @param ssl Path to the onnx file.
     * @param vits Pass null for a .qnn or .neuron in decoder1. For export only, pass the package here.
     * @param sv Path to the onnx file.
     * @param chineseBert Path to the chinese-roberta.onnx file, or null to disable Chinese BERT.
     * @param vocab Path to the vocab.txt file, or null to disable Chinese BERT.
     */
    fun openGPTSoVITSV2ProModelFile(encoder: String, decoder1: String?, decoder2: String?, ssl: String?, vits: String?, sv: String?,
                                     chineseBert: String? = null, vocab: String? = null) {
        check(openGPTSoVITSV2ProModelFile(voice, encoder, decoder1, decoder2, ssl, vits, sv, chineseBert, vocab))
    }

    /**
     * Selects quantization for GPT-SoVITS V2 Pro and Qwen3-TTS (0.6B and 1.7B) ONNX models.
     * Call before opening a model. Use the default mode for compiled packages.
     *
     * @param mode [AILIA_VOICE_QUANTIZATION_NONE] (default) or [AILIA_VOICE_QUANTIZATION_INT8].
     * @throws AiliaVoiceException If the mode is invalid, unavailable or a model is already open.
     */
    fun setQuantizationMode(mode: Int) {
        check(nativeSetQuantizationMode(voice, mode))
    }

    /**
     * Configures QNN low-memory graph switching before opening a model.
     *
     * It is disabled by default. Enabling it can increase synthesis latency.
     * @throws AiliaVoiceException If a model is already open or QNN is unavailable.
     */
    fun setQNNGraphSwitching(enabled: Boolean) {
        check(nativeSetQNNGraphSwitching(voice, enabled))
    }

    /**
     * Opens the Qwen3-TTS model files.
     *
     * For QNN or Neuron, use the ONNX encoder, pass the package as decoder,
     * and pass null for prompt, codecEmbedding, talker, talker1 and codePredictor.
     *
     * @param encoder Path to the qwen3_tts_encoder_*.onnx file.
     * @param prompt Path to the Prompt ONNX file or null for QNN or Neuron.
     * @param codecEmbedding Path to the Codec Embedding ONNX file or null for QNN or Neuron.
     * @param talker Path to the Talker ONNX file or null for QNN or Neuron.
     * @param talker1 Pass null on Android.
     * @param codePredictor Path to the Code Predictor ONNX file or null for QNN or Neuron.
     * @param decoder Path to the Window Decoder ONNX file or .qnn or .neuron package.
     * @param vocab Path to the vocab.json file.
     * @param merges Path to the merges.txt file.
     */
    fun openQwen3TTSModelFile(encoder: String, prompt: String?, codecEmbedding: String?, talker: String?, talker1: String? = null,
                              codePredictor: String?, decoder: String, vocab: String, merges: String) {
        check(openQwen3TTSModelFile(voice, encoder, prompt, codecEmbedding, talker, talker1, codePredictor, decoder, vocab, merges))
    }

    /**
     * Sets the number of CFM sampling steps.
     *
     * Supported by GPT-SoVITS V3.
     *
     * @param steps Number of sampling steps.
     */
    fun setSampleSteps(steps: Int) {
        check(setSampleSteps(voice, steps))
    }

    /**
     * Sets the speech speed for synthesis.
     *
     * Supported by GPT-SoVITS V2 and V3. Not effective for V1.
     *
     * @param speed Speed value (default 1.0, must be greater than 0).
     */
    fun setSpeed(speed: Float) {
        check(setSpeed(voice, speed))
    }

    /**
     * Sets the sampling parameters of speech synthesis at once.
     *
     * A negative value uses the model's default. Qwen3-TTS defaults: temperature 0.9, top_k 50, top_p 1.0,
     * repetition_penalty 1.5 (over the last 64 generated tokens). GPT-SoVITS also uses them; Tacotron2 does not.
     *
     * @param temperature Temperature (greater than 0).
     * @param topK Sample from the topK most likely tokens (1 or more).
     * @param topP Sample from the most likely tokens whose cumulative probability reaches topP (greater than 0 and at
     *   most 1; 1 disables it).
     * @param repetitionPenalty Divisor of the scores of tokens already generated (greater than 0; 1 disables it).
     */
    fun setSamplingParameters(temperature: Float = -1.0f, topK: Int = -1, topP: Float = -1.0f, repetitionPenalty: Float = -1.0f) {
        check(setSamplingParameters(voice, temperature, topK, topP, repetitionPenalty))
    }

    /**
     * Sets the seed of the random numbers of speech synthesis.
     *
     * Qwen3-TTS initializes the Talker and Code Predictor with this seed for each sentence.
     * Each retry uses a seed derived from the specified seed and the retry number.
     * See [setMaxRetryCount].
     *
     * @param seed Seed (0 or more, 0 by default).
     */
    fun setSeed(seed: Int) {
        check(setSeed(voice, seed))
    }

    /**
     * Sets the limit of the audio frames one generation generates (12.5 frames per second).
     *
     * Qwen3-TTS only.
     *
     * @param maxNewTokens 0 sets it from the length of the text (the default; at least 192 frames, about 15 s), -1 is
     *   the model's maximum, and 1 or more is the number of frames.
     */
    fun setMaxNewTokens(maxNewTokens: Int) {
        check(setMaxNewTokens(voice, maxNewTokens))
    }

    /**
     * Sets how many times a generation that did not reach the end of the sentence (EOS) is run again at most.
     *
     * [synthesizeVoice] generates the text again from its beginning with another seed and keeps only the audio of the
     * generation that reached EOS. Qwen3-TTS only; streaming does not generate again (see
     * [AILIA_VOICE_STATUS_EOS_NOT_REACHED]).
     *
     * @param maxRetryCount The most times to generate again (0 or more, 3 by default; 0 does not generate again).
     */
    fun setMaxRetryCount(maxRetryCount: Int) {
        check(setMaxRetryCount(voice, maxRetryCount))
    }

    /**
     * Sets the language for speech synthesis.
     *
     * Qwen3-TTS only. GPT-SoVITS selects the language with the G2P type, so this is not used.
     *
     * @param language Language code ("auto", "zh", "en", "ja", "ko", "de", "fr", "ru", "pt", "es" or "it").
     */
    fun setLanguage(language: String) {
        check(setLanguage(voice, language))
    }

    /**
     * Sets the model type for G2P processing.
     *
     * Sets the model type when using G2P standalone without loading model files. It is set automatically when a
     * model is opened.
     *
     * @param modelType One of the AILIA_VOICE_MODEL_TYPE_* constants.
     */
    fun setModelType(modelType: Int) {
        check(setModelType(voice, modelType))
    }

    /**
     * Extracts full-context labels from Japanese text.
     *
     * Open the Open JTalk dictionary with [openDictionaryFile] before calling this method.
     *
     * @param text Japanese input text.
     * @return Newline-separated full-context labels, or an empty string for empty input.
     */
    fun extractFullContext(text: String): String {
        check(extractFullContext(voice, text))
        return getFeatures(voice) ?: throw AiliaVoiceException(
            "Could not read full-context labels", AILIA_VOICE_STATUS_OTHER_ERROR)
    }

    /**
     * Specifies the voice that will serve as the timbre for speech synthesis.
     *
     * @param buf PCM data of the reference audio (interleaved if multi channel).
     * @param bufSize Size of the PCM data in bytes.
     * @param channels Number of channels.
     * @param samplingRate Sampling rate (Hz).
     * @param features Features of the reference text obtained by [g2p].
     *   For Qwen3-TTS, pass the reference text as it is (Qwen3-TTS does not use G2P).
     */
    fun setReferenceAudio(buf: FloatArray, bufSize: Int, channels: Int, samplingRate: Int, features: String) {
        check(setReference(voice, buf, bufSize, channels, samplingRate, features))
    }

    /**
     * Gets the reference data: what the model computed from the reference audio of [setReferenceAudio].
     *
     * Available for Qwen3-TTS and GPT-SoVITS V2 Pro with a GE-enabled VITS model.
     * The data contains the transcript, reference codes and speaker embeddings, with no audio.
     *
     * @return Reference data.
     */
    fun getReferenceData(): ByteArray {
        val status = IntArray(1)
        val data = getReferenceData(voice, status)
        check(status[0])
        return checkNotNull(data)
    }

    /**
     * Sets the reference data of [getReferenceData] as the reference, in place of [setReferenceAudio].
     *
     * It can be set before the model is opened.
     *
     * @param data Reference data from the same V2 Pro model or a Qwen3-TTS model of the same size.
     */
    fun setReferenceData(data: ByteArray) {
        check(setReferenceData(voice, data))
    }

    /**
     * Converts graphemes to phonemes (G2P).
     *
     * @param text Input string.
     * @param g2pType Type of the G2P, one of the AILIA_VOICE_G2P_TYPE_* constants.
     * @return Feature string of the phonemes.
     */
    fun g2p(text : String, g2pType: Int = AILIA_VOICE_G2P_TYPE_GPT_SOVITS_JA) : String {
        check(graphemeToPhoneme(voice, text, g2pType))
        val featureLength = getFeatureLength(voice)
        var features: String? = ""
        if (featureLength > 0) {
            features = getFeatures(voice)
            return features!!
        }
        return ""
    }

    /**
     * Synthesizes voice from the input text.
     *
     * For GPT-SoVITS, pass the feature string obtained by [g2p].
     * For Qwen3-TTS, pass the text as it is. While streaming (after [streamingStart]),
     * use [streamingPushText] and [streamingCompute] instead.
     *
     * @param text Input text or feature string.
     * @return Synthesized audio.
     * @throws AiliaVoiceException With [AILIA_VOICE_STATUS_EOS_NOT_REACHED] when Qwen3-TTS reached the generation
     *   limit without generating the end of the sentence (EOS), also after the retries of [setMaxRetryCount]. The
     *   audio of this call is not returned.
     */
    fun synthesizeVoice(text: String): AudioData {
        check(inference(voice, text))
        val waveInfo = getWaveInfo(voice)!!
        val samples = waveInfo[0]
        val channels = waveInfo[1]
        val samplingRate = waveInfo[2]
        val bufferSize = samples * channels * 4
        val waveBuffer = FloatArray(samples * channels)
        check(getWave(voice, waveBuffer, bufferSize))
        val data = AudioData(samplingRate = samplingRate, channels = channels, data = waveBuffer)
        return data
    }

    /**
     * Audio of one [streamingCompute] call.
     *
     * @property audio PCM generated by this call (possibly empty).
     * @property more Whether another [streamingCompute] call can continue without new text.
     * @property eosNotReached Whether a sentence that ended in this call after [streamingFlush] reached the generation
     *   limit without generating the end of the sentence (EOS). Streaming does not generate it again: its audio is in
     *   [audio], and streaming goes on with the next sentence.
     */
    data class StreamingAudioData(val audio: AudioData, val more: Boolean, val eosNotReached: Boolean = false)

    /**
     * Starts streaming for Qwen3-TTS, discarding unprocessed text and the current sentence.
     *
     * Open the model and set the reference audio first. Adding text ([streamingPushText],
     * [streamingFlush]) returns immediately without computing ([streamingCompute]). The functions of one
     * instance are not thread-safe: call them from the same thread, [streamingPushText] and
     * [streamingFlush] included.
     *
     * @param language Language code to set with [setLanguage], or null to keep the current one.
     */
    fun streamingStart(language: String? = null) {
        check(streamingStart(voice))
        if (language != null) setLanguage(language)
    }

    /**
     * Adds text without computing.
     *
     * @param text Text to add, such as an LLM delta. It may be empty.
     */
    fun streamingPushText(text: String) {
        check(streamingPushText(voice, text))
    }

    /**
     * Ends the text added so far, without computing.
     *
     * Call it once, at the end of the text (the end of an LLM response); long text is split into sentences
     * automatically.
     */
    fun streamingFlush() {
        check(streamingFlush(voice))
    }

    /**
     * Generates up to 8 audio frames (0.64 s) from the added text.
     *
     * Call it again while [StreamingAudioData.more] is true, and wait for more text when it is false.
     *
     * @return Audio generated by this call (possibly empty), whether another call can continue, and whether a
     *   sentence reached the generation limit without EOS.
     */
    fun streamingCompute(): StreamingAudioData {
        val more = IntArray(1)
        val eosNotReached = checkStreaming(streamingCompute(voice, more))
        return StreamingAudioData(streamingWave(), more[0] != 0, eosNotReached)
    }

    /**
     * Ends streaming and restores normal inference mode.
     *
     * It computes nothing: text not yet computed and the sentence being generated are discarded. At the end of the
     * text, call [streamingFlush] and [streamingCompute] until [StreamingAudioData.more] is false before it. To stop
     * midway, call it as well.
     */
    fun streamingEnd() {
        check(streamingEnd(voice))
    }

    // AILIA_VOICE_STATUS_EOS_NOT_REACHED is reported, not thrown: the stream and the audio of the call stay valid.
    // Returns whether the status is AILIA_VOICE_STATUS_EOS_NOT_REACHED.
    private fun checkStreaming(status: Int): Boolean {
        if (status == AILIA_VOICE_STATUS_EOS_NOT_REACHED) return true
        check(status)
        return false
    }

    private fun streamingWave(): AudioData {
        val info = getWaveInfo(voice) ?: error("Could not read streaming wave information")
        val pcm = FloatArray(info[0] * info[1])
        check(getWave(voice, pcm, pcm.size * 4))
        return AudioData(info[2], info[1], pcm)
    }

    private fun getErrorDetail(): String? {
        return getErrorDetail(voice)
    }

    /**
     * Releases the native resources.
     */
    override fun close() {
        if (voice != 0L) {
            destroy(voice)
            voice = 0L
        }
    }

    private external fun create(envId: Int, numThread: Int, memoryMode: Int, flags: Int): Long
    private external fun destroy(voice: Long)
    private external fun setUserDictionaryFile(voice: Long, path: String, dictionaryType: Int): Int
    private external fun openDictionaryFile(voice: Long, path: String, dictionaryType: Int): Int
    private external fun openModelFile(voice: Long, encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String, modelType: Int, cleanerType: Int): Int
    private external fun openTacotron2ModelFile(voice: Long, encoder: String, decoder1: String, decoder2: String, wave: String, cleanerType: Int): Int
    private external fun openGPTSoVITSV1ModelFile(voice: Long, encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String): Int
    private external fun openGPTSoVITSV2ModelFile(voice: Long, encoder: String, decoder1: String, decoder2: String, wave: String, ssl: String, chineseBert: String?, vocab: String?): Int
    private external fun openGPTSoVITSV3ModelFile(voice: Long, encoder: String, decoder1: String, decoder2: String, ssl: String, vq: String, cfm: String, bigvgan: String, chineseBert: String?, vocab: String?): Int
    private external fun openGPTSoVITSV2ProModelFile(voice: Long, encoder: String, decoder1: String?, decoder2: String?, ssl: String?, vits: String?, sv: String?, chineseBert: String?, vocab: String?): Int
    private external fun openQwen3TTSModelFile(voice: Long, encoder: String, prompt: String?, codecEmbedding: String?, talker: String?, talker1: String?, codePredictor: String?, decoder: String, vocab: String, merges: String): Int
    private external fun nativeSetQuantizationMode(voice: Long, mode: Int): Int
    private external fun nativeSetQNNGraphSwitching(voice: Long, enabled: Boolean): Int
    private external fun setSampleSteps(voice: Long, steps: Int): Int
    private external fun setSpeed(voice: Long, speed: Float): Int
    private external fun setSamplingParameters(voice: Long, temperature: Float, topK: Int, topP: Float, repetitionPenalty: Float): Int
    private external fun setSeed(voice: Long, seed: Int): Int
    private external fun setMaxNewTokens(voice: Long, maxNewTokens: Int): Int
    private external fun setMaxRetryCount(voice: Long, maxRetryCount: Int): Int
    private external fun setLanguage(voice: Long, language: String): Int
    private external fun setModelType(voice: Long, modelType: Int): Int
    private external fun graphemeToPhoneme(voice: Long, text: String, g2pType: Int): Int
    private external fun extractFullContext(voice: Long, text: String): Int
    private external fun getFeatureLength(voice: Long): Int
    private external fun getFeatures(voice: Long): String?
    private external fun setReference(voice: Long, buf: FloatArray, bufSize: Int, channels: Int, samplingRate: Int, features: String): Int
    private external fun getReferenceData(voice: Long, status: IntArray): ByteArray?
    private external fun setReferenceData(voice: Long, data: ByteArray): Int
    // Qwen3-TTS only. PushText/Flush add text without computing; Compute generates audio.
    private external fun streamingStart(handle: Long): Int
    private external fun streamingPushText(handle: Long, text: String): Int
    private external fun streamingFlush(handle: Long): Int
    private external fun streamingCompute(handle: Long, more: IntArray): Int
    private external fun streamingEnd(handle: Long): Int

    private external fun inference(voice: Long, text: String): Int
    private external fun getWaveInfo(voice: Long): IntArray?
    private external fun getWave(voice: Long, buf: FloatArray, bufSize: Int): Int
    private external fun getErrorDetail(voice: Long): String?
}
