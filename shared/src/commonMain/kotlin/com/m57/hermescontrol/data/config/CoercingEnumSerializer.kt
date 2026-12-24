package com.m57.hermescontrol.data.config

import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * An enum serializer that reads a name this build does not know as [fallback] instead of throwing.
 *
 * kotlinx's enum decoder throws on an unknown constant. `ServerStoreSerializer` turns any decode
 * failure into `defaultValue`, so a single unknown field would cost the user their base URL, their
 * connection profiles and their pinned models. Running an older build against a store written by a
 * newer one is the ordinary way to reach this, and "lose everything" is the wrong answer to it.
 */
class CoercingEnumSerializer<T : Enum<T>>(
    private val serializer: KSerializer<T>,
    private val fallback: T,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor get() = serializer.descriptor

    override fun serialize(
        encoder: Encoder,
        value: T,
    ) = serializer.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): T =
        try {
            serializer.deserialize(decoder)
        } catch (_: SerializationException) {
            fallback
        }
}

/**
 * [ChatItemVisibility] stored by name, tolerant of a name written by a newer build.
 *
 * The fallback is [ChatItemVisibility.COLLAPSED] — the default a new install has, and the state
 * that hides least: the card is still one tap away.
 */
object ChatItemVisibilitySerializer :
    KSerializer<ChatItemVisibility> by CoercingEnumSerializer(
        ChatItemVisibility.serializer(),
        ChatItemVisibility.COLLAPSED,
    )

/** [ComposerSendMode] stored by name, tolerant of a name written by a newer build. */
object ComposerSendModeSerializer :
    KSerializer<ComposerSendMode> by CoercingEnumSerializer(
        ComposerSendMode.serializer(),
        ComposerSendMode.ENTER_SENDS,
    )

/** [ThemePreference] stored by name, tolerant of a name written by a newer build. */
object ThemePreferenceSerializer :
    KSerializer<ThemePreference> by CoercingEnumSerializer(
        ThemePreference.serializer(),
        ThemePreference.SYSTEM,
    )

/** [ThemePreset] stored by name, tolerant of a name written by a newer build. */
object ThemePresetSerializer :
    KSerializer<ThemePreset> by CoercingEnumSerializer(
        ThemePreset.serializer(),
        ThemePreset.DEFAULT,
    )
