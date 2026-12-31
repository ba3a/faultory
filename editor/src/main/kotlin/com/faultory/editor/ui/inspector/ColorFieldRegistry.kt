package com.faultory.editor.ui.inspector

import com.faultory.core.content.TerrainDefinition
import com.faultory.core.effects.Burst
import com.faultory.core.effects.CashText
import com.faultory.core.effects.Flash
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapProp
import com.faultory.core.theme.UiTheme
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.serializer

/** The fields that hold a colour text, by owner and name as [IdReferenceRegistry] has references. */
object ColorFieldRegistry {

    private val fields: Set<Pair<String, String>> = buildSet {
        for (owner in listOf(TerrainDefinition::class, MapActor::class, MapProp::class)) {
            add(serializer(owner.java).descriptor.serialName to "fallbackColor")
        }
        add(serializer(Flash::class.java).descriptor.serialName to "color")
        add(serializer(Burst::class.java).descriptor.serialName to "colors")
        for (field in listOf("gainColor", "lossColor")) {
            add(serializer(CashText::class.java).descriptor.serialName to field)
        }
        // Every part of the theme but the motion, the font and the art holds colours and nothing else.
        val theme = UiTheme.serializer().descriptor
        val colorless = setOf(
            UiTheme.Motion.serializer().descriptor.serialName,
            UiTheme.Font.serializer().descriptor.serialName,
            UiTheme.Art.serializer().descriptor.serialName
        )
        for (index in 0 until theme.elementsCount) {
            val part = theme.getElementDescriptor(index)
            if (part.serialName in colorless) continue
            for (field in 0 until part.elementsCount) add(part.serialName to part.getElementName(field))
        }
    }

    fun isColor(ownerChain: List<SerialDescriptor>, fieldName: String): Boolean =
        (ownerChain.last().serialName.removeSuffix("?") to fieldName) in fields
}
