package com.faultory.core.theme

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.Hinting

/**
 * How the interface font is drawn, in the game and in the editor's sample. Glyphs are one bit deep, so
 * without hinting a thin part between two pixel centres is lost: the dot of "i", the tail of "щ".
 */
fun interfaceFontParameter(size: Int, characters: String) = FreeTypeFontParameter().also {
    it.size = size
    it.characters = characters
    it.minFilter = Texture.TextureFilter.Nearest
    it.magFilter = Texture.TextureFilter.Nearest
    it.mono = true
    it.hinting = Hinting.Slight
}
