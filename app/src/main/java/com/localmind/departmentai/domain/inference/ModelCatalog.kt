package com.localmind.departmentai.domain.inference

data class DownloadableModel(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val license: String,
    val description: String,
    val isRecommended: Boolean = false
) {
    val sizeMb: Int get() = (sizeBytes / (1024L * 1024L)).toInt()
}

object ModelCatalog {
    val models: List<DownloadableModel> = listOf(
        DownloadableModel(
            id = "smollm2-360m-q4km",
            displayName = "SmolLM2-360M-Instruct (Fast)",
            fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
            sizeBytes = 270_590_880L,
            license = "Apache-2.0",
            description = "Fastest local responses on mobile CPUs (~258 MB). Great for quick offline Q&A and low-RAM phones.",
            isRecommended = true
        ),
        DownloadableModel(
            id = "qwen2.5-0.5b-q4km",
            displayName = "Qwen2.5-0.5B-Instruct (Balanced)",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sizeBytes = 491_400_032L,
            license = "Apache-2.0",
            description = "Stronger reasoning & citation adherence (~469 MB). Best on phones with 4 GB+ RAM.",
            isRecommended = false
        )
    )
}
