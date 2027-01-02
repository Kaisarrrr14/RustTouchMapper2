package com.touchmapper.alpha.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class MappingType {
    SINGLE_TAP,
    RAPID_TAP,
    JOYSTICK_UP,
    JOYSTICK_DOWN,
    JOYSTICK_LEFT,
    JOYSTICK_RIGHT,
    SWIPE,
    MACRO
}

@Serializable
data class KeyMapping(
    val id: String = UUID.randomUUID().toString(),
    val keyCode: Int,
    val keyName: String,
    val targetX: Float,
    val targetY: Float,
    val type: MappingType = MappingType.SINGLE_TAP,
    val radius: Float = 0f
)

@Serializable
data class MappingProfile(
    val id: String = "default",
    val name: String = "Default FPS Profile",
    val packageName: String = "com.example.game",
    val mappings: List<KeyMapping> = listOf(
        KeyMapping(keyCode = 29, keyName = "A", targetX = 350f, targetY = 700f, type = MappingType.JOYSTICK_LEFT),
        KeyMapping(keyCode = 32, keyName = "D", targetX = 550f, targetY = 700f, type = MappingType.JOYSTICK_RIGHT),
        KeyMapping(keyCode = 51, keyName = "W", targetX = 450f, targetY = 600f, type = MappingType.JOYSTICK_UP),
        KeyMapping(keyCode = 47, keyName = "S", targetX = 450f, targetY = 800f, type = MappingType.JOYSTICK_DOWN),
        KeyMapping(keyCode = 62, keyName = "SPACE", targetX = 1700f, targetY = 900f, type = MappingType.SINGLE_TAP)
    ),
    val screenWidth: Int = 1920,
    val screenHeight: Int = 1080,
    val isEnabled: Boolean = true
) {
    fun toJson(): String {
        return jsonConfig.encodeToString(this)
    }

    companion object {
        private val jsonConfig = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

        fun fromJson(jsonStr: String): MappingProfile {
            return try {
                jsonConfig.decodeFromString(jsonStr)
            } catch (e: Exception) {
                MappingProfile()
            }
        }
    }
}
