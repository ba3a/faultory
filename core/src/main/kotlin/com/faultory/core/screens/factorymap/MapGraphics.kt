package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable

/** The map screen's own GL resources. */
class MapGraphics : Disposable {
    /** One white pixel: fallback shapes draw through the sprite batch, so they sort with sprites. */
    val pixel: Texture = Pixmap(1, 1, Pixmap.Format.RGBA8888).let { pixmap ->
        pixmap.setColor(Color.WHITE)
        pixmap.fill()
        Texture(pixmap).also { pixmap.dispose() }
    }

    /** Removes colour, which a tint cannot do. */
    val greyscale: ShaderProgram = ShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER).also {
        check(it.isCompiled) { "Greyscale shader failed to compile: ${it.log}" }
    }

    override fun dispose() {
        pixel.dispose()
        greyscale.dispose()
    }

    private companion object {
        val VERTEX_SHADER = """
            attribute vec4 ${ShaderProgram.POSITION_ATTRIBUTE};
            attribute vec4 ${ShaderProgram.COLOR_ATTRIBUTE};
            attribute vec2 ${ShaderProgram.TEXCOORD_ATTRIBUTE}0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            void main() {
                v_color = ${ShaderProgram.COLOR_ATTRIBUTE};
                v_color.a = v_color.a * (255.0 / 254.0);
                v_texCoords = ${ShaderProgram.TEXCOORD_ATTRIBUTE}0;
                gl_Position = u_projTrans * ${ShaderProgram.POSITION_ATTRIBUTE};
            }
        """.trimIndent()

        val FRAGMENT_SHADER = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            uniform sampler2D u_texture;
            void main() {
                vec4 color = v_color * texture2D(u_texture, v_texCoords);
                float grey = dot(color.rgb, vec3(0.299, 0.587, 0.114));
                gl_FragColor = vec4(vec3(grey), color.a);
            }
        """.trimIndent()
    }
}
