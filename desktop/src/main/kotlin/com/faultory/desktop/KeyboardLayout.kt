package com.faultory.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.DefaultLwjgl3Input
import org.lwjgl.glfw.GLFW

/** What the active keyboard layout prints on a key. */
object KeyboardLayout {
    /** GLFW codes of the keys that print a character, by LibGDX code. The number pad is not among them. */
    private val printing: Map<Int, Int> by lazy {
        val input = Gdx.input as? DefaultLwjgl3Input ?: return@lazy emptyMap()
        (GLFW.GLFW_KEY_APOSTROPHE..GLFW.GLFW_KEY_WORLD_2).associateBy(input::getGdxKeyCode)
    }

    /**
     * Null for a key without a printed character, and for a letter of another script: such keyboards
     * print the Latin letters too, and the name must not change when the player switches the script.
     */
    fun labelOf(keycode: Int): String? = printing[keycode]
        ?.let { GLFW.glfwGetKeyName(it, 0) }
        ?.takeIf { name -> name.isNotBlank() && name.all(::isLatinOrSymbol) }
        ?.let { name -> name.uppercase().takeIf { it.length == name.length } ?: name }

    private fun isLatinOrSymbol(char: Char): Boolean =
        !char.isLetter() || Character.UnicodeScript.of(char.code) == Character.UnicodeScript.LATIN
}
