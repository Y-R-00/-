package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.AppConstants
import java.io.File

data class AiCoreDiagnostics(
    val apiLevel: Int,
    val aiCorePackageInstalled: Boolean,
    val eligible: Boolean,
    val statusMessageEn: String,
    val statusMessageAr: String
)

data class LlamaCppDiagnostics(
    val modelName: String,
    val useMmap: Boolean,
    val primaryAbi: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val modelFilePath: String,
    val modelFilePresent: Boolean,
    val contextWindow: Int,
    val threads: Int,
    val statusEn: String,
    val statusAr: String
)

/**
 * Manages on-device AI capability checks, Android AICore (Gemini Nano) readiness,
 * and llama.cpp (Qwen2.5-1.5B-Instruct Q4_K_M, use_mmap = true) prompt formatting.
 */
object OnDeviceAiManager {

    const val AICORE_PACKAGE = "com.google.android.aicore"

    fun inspectAiCore(context: Context): AiCoreDiagnostics {
        val sdk = Build.VERSION.SDK_INT
        val installed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    AICORE_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(AICORE_PACKAGE, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
        val eligible = sdk >= 34 && installed
        return AiCoreDiagnostics(
            apiLevel = sdk,
            aiCorePackageInstalled = installed,
            eligible = eligible,
            statusMessageEn = when {
                eligible -> "AICore system service detected. Add ML Kit GenAI Prompt API (API 26+) on supported Pixel/flagship hardware to run Gemini Nano directly."
                sdk < 34 -> "Android API $sdk detected (AICore requires Android 14 / API 34+). Routing fallback to Cloud Gemini."
                else -> "com.google.android.aicore is not installed on this device. Routing fallback to Cloud Gemini."
            },
            statusMessageAr = when {
                eligible -> "تم اكتشاف خدمة AICore. يدعم الجهاز تشغيل Gemini Nano عبر Google AI Edge."
                sdk < 34 -> "إصدار أندرويد API $sdk (يتطلب AICore أندرويد 14 / API 34+). سيتم التحويل التلقائي إلى Gemini السحابي."
                else -> "خدمة AICore غير مثبتة على هذا الجهاز. سيتم التحويل التلقائي إلى Gemini السحابي."
            }
        )
    }

    fun inspectLlamaCpp(
        context: Context,
        useMmap: Boolean,
        modelPath: String,
        contextSize: Int,
        threads: Int
    ): LlamaCppDiagnostics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val exists = modelPath.isNotBlank() && File(modelPath).exists()
        val hasArm64 = Build.SUPPORTED_ABIS.any { it.contains("arm64") }

        val statusEn = when {
            !exists -> "GGUF weights not imported yet. Select ${AppConstants.LLAMA_MODEL_NAME} (~1.1 GB) via SAF and build with native libllama.so (use_mmap=$useMmap)."
            !hasArm64 -> "Non-ARM64 ABI ($abi). Expect reduced throughput; recommended ARM64-v8a."
            availMb < 1400 -> "Low free RAM (${availMb}MB). Enable use_mmap = true and limit n_ctx to 2048."
            else -> "Ready for llama.cpp JNI bridge (use_mmap=$useMmap, n_ctx=$contextSize, threads=$threads)."
        }
        val statusAr = when {
            !exists -> "لم يتم استيراد ملف النموذج GGUF بعد. اختر ملف ${AppConstants.LLAMA_MODEL_NAME} (~1.1 GB) مع تفعيل use_mmap=$useMmap."
            !hasArm64 -> "المعمارية ($abi) ليست ARM64؛ يُوصى بأجهزة ARM64-v8a للأداء الأمثل."
            availMb < 1400 -> "الذاكرة الحرة منخفضة (${availMb}MB). أبقِ use_mmap=true وقلّص السياق إلى 2048."
            else -> "جاهز لربط محرك llama.cpp JNI (use_mmap=$useMmap, n_ctx=$contextSize, threads=$threads)."
        }
        return LlamaCppDiagnostics(
            modelName = AppConstants.LLAMA_MODEL_NAME,
            useMmap = useMmap,
            primaryAbi = abi,
            totalRamMb = totalMb,
            availableRamMb = availMb,
            modelFilePath = modelPath,
            modelFilePresent = exists,
            contextWindow = contextSize,
            threads = threads,
            statusEn = statusEn,
            statusAr = statusAr
        )
    }

    /**
     * Builds a token-budgeted Qwen2.5 ChatML formatted prompt optimized for llama.cpp.
     */
    fun formatQwenChatMlPrompt(
        systemPrompt: String,
        history: List<ChatTurn>,
        userPrompt: String,
        maxCharsBudget: Int = 6000
    ): String {
        val sb = StringBuilder()
        val sys = systemPrompt.ifBlank {
            "You are Glock Yousivar AI running locally with Qwen2.5-1.5B-Instruct (Q4_K_M)."
        }
        sb.append("<|im_start|>system\n").append(sys).append("<|im_end|>\n")

        val includedHistory = mutableListOf<ChatTurn>()
        var remaining = (maxCharsBudget - sb.length - userPrompt.length - 120).coerceAtLeast(0)
        for (turn in history.asReversed()) {
            val cost = turn.text.length + 32
            if (cost <= remaining) {
                includedHistory.add(0, turn)
                remaining -= cost
            } else break
        }
        for (turn in includedHistory) {
            val roleTag = if (turn.role == "assistant") "assistant" else "user"
            sb.append("<|im_start|>").append(roleTag).append("\n")
                .append(turn.text.trim())
                .append("<|im_end|>\n")
        }
        sb.append("<|im_start|>user\n").append(userPrompt.trim()).append("<|im_end|>\n")
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }
}
