/**
 * tools-for-your-hobby
 * https://www.tfyh.org
 * Copyright  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.tfyh.jfx.design

import javafx.scene.text.Font
import javafx.scene.text.FontPosture
import javafx.scene.text.FontWeight
import org.tfyh.data.Config
import org.tfyh.util.ResProviderIF
import java.io.ByteArrayInputStream

object AppFonts {

    enum class Family(val familyNameRegular: String, val fileNameRegular: String,
                      val familyNameItalic: String, val fileNameItalic: String,
                      val familyNameBold: String, val fileNameBold: String,
                      val familyNameBoldItalic: String, val fileNameBoldItalic: String
    ) {
        PROMPT("Prompt","prompt_medium.ttf",
            "Prompt","prompt_italic.ttf",
            "Prompt Bold","prompt_bold.ttf",
            "Prompt Bold","prompt_bold_italic.ttf")
    }

    private val fontZoom = Config.singleton().getItem(".theme.typography.zoom").value()
    private val pFontSize = AppDimensions.P_FONT_SIZE *
            (if ((fontZoom is Double) && (fontZoom > 0.3)) fontZoom else 1.0)

    // font zooms shall all be different
    private const val SMALL_FONT_ZOOM = 0.85
    private const val BTN_FONT_ZOOM = 1.15
    private const val H3_FONT_ZOOM = 1.12
    private const val H2_FONT_ZOOM = 1.3
    private const val H1_FONT_ZOOM = 1.5

    // Default fonts. Will be used on UI complexity level 1
    var small : Font = Font.font(pFontSize * SMALL_FONT_ZOOM)
    var p : Font = Font.font(pFontSize)
    var b : Font = Font.font(pFontSize)
    var i : Font = Font.font(pFontSize)
    var h1 : Font = Font.font(pFontSize * H1_FONT_ZOOM)
    var h2 : Font = Font.font(pFontSize * H2_FONT_ZOOM)
    var h3 : Font = Font.font(pFontSize * H3_FONT_ZOOM)
    var btn : Font = Font.font(pFontSize * BTN_FONT_ZOOM)

    /**
     * Load a font resource. The result is not returned as it can be used as resource through the Font object.
     */
    fun loadFont(resProvider: ResProviderIF, fileName: String) {
        val fontAsStream = ByteArrayInputStream(resProvider.getFont(fileName))
        Font.loadFont(fontAsStream, 16.0)
    }

    /**
     * load all relevant fonts
     */
    fun load(resProvider: ResProviderIF, family: Family) {
        if (Config.singleton().uiComplexity == 1)
            return
        loadFont(resProvider, family.fileNameRegular)
        p = Font.font(family.familyNameRegular, FontWeight.MEDIUM,FontPosture.REGULAR, pFontSize)
        loadFont(resProvider, family.fileNameItalic)
        i = Font.font(family.familyNameItalic, FontWeight.MEDIUM,FontPosture.ITALIC, pFontSize)
        loadFont(resProvider, family.fileNameBold)
        b = Font.font(family.familyNameBold, FontWeight.BOLD,FontPosture.REGULAR, pFontSize)
        btn = Font.font(family.familyNameBold, FontWeight.BOLD,FontPosture.REGULAR, pFontSize * H3_FONT_ZOOM)
        h1 = Font.font(family.familyNameBold, FontWeight.BOLD,FontPosture.REGULAR, pFontSize * H1_FONT_ZOOM)
        h2 = Font.font(family.familyNameBold, FontWeight.BOLD,FontPosture.REGULAR, pFontSize * H2_FONT_ZOOM)
        loadFont(resProvider, family.fileNameBoldItalic)
        h3 = Font.font(family.familyNameBoldItalic, FontWeight.BOLD, FontPosture.ITALIC,pFontSize * H3_FONT_ZOOM)
    }

}