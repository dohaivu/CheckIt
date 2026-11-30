package com.checkit.domain.journal

import com.checkit.domain.JournalEntry

val MoodHappyEmojis = listOf("😀", "😃", "😄", "😊", "🥳", "✨", "💛", "🌈", "🎈", "☀️")
val MoodEnergeticEmojis = listOf("🔥", "⚡", "🤩", "🚀", "🎉", "💪", "🧡", "🎸", "🏆", "🏃")
val MoodCalmEmojis = listOf("😌", "🌿", "🌊", "🧘", "🕊️", "☁️", "💚", "🍃", "🛶", "🕯️")
val MoodSadEmojis = listOf("😢", "😭", "😔", "🌧️", "💔", "☁️", "💙", "🥀", "🌑", "📻")
val MoodFocusedEmojis = listOf("🎯", "💻", "📚", "🧠", "✍️", "🧐", "💜", "🛠️", "♟️", "🧪")
val MoodTiredEmojis = listOf("😴", "🥱", "🔋", "💤", "🛌", "🚶", "🤎", "☕", "🔌", "🏠")
val MoodWorriedEmojis = listOf("😟", "😰", "😨", "😦", "😧", "😖", "😬", "🫨", "🆘", "⚠️")
val MoodLovedEmojis = listOf("🥰", "😍", "😘", "💖", "🌹", "🧸", "❤️", "🥂", "💍", "💌")

/** Coarse mood categories offered as journal-history filters. */
enum class MoodFilter(val label: String, val emojis: List<String>) {
    Good(
        "😀",
        MoodHappyEmojis + MoodEnergeticEmojis + MoodCalmEmojis + MoodLovedEmojis
    ),
    Bad(
        "😟",
        MoodSadEmojis + MoodTiredEmojis + MoodWorriedEmojis
    )
}

fun JournalEntry.isGoodMood(): Boolean {
    val goodMoods = MoodHappyEmojis + MoodEnergeticEmojis + MoodCalmEmojis + MoodLovedEmojis
    return moods.any { it in goodMoods }
}
