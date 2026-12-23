package com.example.core

data class SocialAccount(
    val id: String,
    val labelEn: String,
    val labelAr: String,
    val handle: String,
    val url: String
)

object AppConstants {
    const val BRAND_DISPLAY = "𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑"
    const val BRAND_ASCII = "Glock Yousivar"
    const val OFFICIAL_IMAGE_URL = "https://i.postimg.cc/mgF69RnC/yr-00.png"
    const val WELCOME_VIDEO_URL = "https://files.catbox.moe/f7cxnk.mp4"

    const val BOOTSTRAP_ADMIN_EMAIL = "yousefshaheen818@gmail.com"
    const val DEVELOPER_NAME = "Yousef Shaheen"
    const val DEVELOPER_EMAIL_GMAIL = "shaheen.group000@gmail.com"
    const val DEVELOPER_EMAIL_YAHOO = "shaheen.group000@yahoo.com"

    const val GEMINI_PRIMARY_MODEL = "gemini-4-hydrogen"
    const val GEMINI_FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val GEMINI_FLASH_MODEL = "gemini-3.8-flash"
    const val LLAMA_MODEL_NAME = "Qwen2.5-1.5B-Instruct (Q4_K_M)"

    const val PRIMARY_TIMEOUT_MS = 25_000L
    const val FALLBACK_TIMEOUT_MS = 35_000L

    val SOCIAL_ACCOUNTS = listOf(
        SocialAccount("tiktok", "TikTok", "تيك توك", "@zix8ii", "https://www.tiktok.com/@zix8ii?_r=1&_d=f3c01a6371bii9&sec_uid="),
        SocialAccount("facebook", "Facebook", "فيسبوك", "Official Page", "https://www.facebook.com/share/19u4QUKFTL/"),
        SocialAccount("snapchat", "Snapchat", "سناب شات", "fi1_oo", "https://www.snapchat.com/add/fi1_oo?share_id=ez2rePla17Q&locale=ar-JO"),
        SocialAccount("telegram", "Telegram", "تيليجرام", "@B0SS_S1", "https://t.me/B0SS_S1"),
        SocialAccount("instagram", "Instagram", "إنستغرام", "@55.0", "https://www.instagram.com/55.0?cplk=cGNucHY5bzlxYzl0"),
        SocialAccount("whatsapp", "WhatsApp", "واتساب", "Direct Chat", "https://wa.link/lc6f5w"),
        SocialAccount("x", "X (Twitter)", "إكس (تويتر)", "@You_sh94", "https://x.com/You_sh94"),
        SocialAccount("threads", "Threads", "ثريدز", "@1.0_v_", "https://www.threads.com/@1.0_v_?invite=0"),
        SocialAccount("linkedin", "LinkedIn", "لينكدإن", "Yousef Z", "https://www.linkedin.com/in/yousef-z-445aba414?utm_source=share_via&utm_content=profile&utm_medium=member_android"),
        SocialAccount("discord", "Discord", "ديسكورد", "Community Server", "https://discord.gg/kgwKFPTmZE"),
        SocialAccount("youtube", "YouTube", "يوتيوب", "@shaheenos", "https://youtube.com/@shaheenos?si=zhAQOa0MO2K6jKiS")
    )
}
