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

package org.tfyh.jfx.ui

import javafx.beans.property.SimpleObjectProperty
import javafx.beans.property.SimpleStringProperty
import javafx.scene.layout.HBox
import javafx.scene.paint.Color
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppFonts

/**
 * Provide a label on the UI according to the fonts and styles of the application.
 * @param text the text to display. It may be tag-styled according to the StyledText class conventions. Such styling
 *          will only apply, if the text is of AppFonts.p size. For larger or smaller the size will be mapped to a non
 *          paragraph font and style which then will be used. Use fun textProperty() to bind and change
 * @param item the item which shall be used as event triggering for mouse clicks on the label
 * @param size the font-size of the label. Will affect the styling, see "text" above
 * @param textColour the colour of the text. Use fun colourProperty() to bind and change
 */
class AppLabel(text: String, val item: Item, val size: Double = AppFonts.p.size, val textColour: Color? = null): HBox() {

    private val textProperty = SimpleStringProperty(text)
    private val colourProperty = SimpleObjectProperty(textColour)

    fun textProperty() = textProperty
    fun colourProperty() = colourProperty

    fun paint() {
        children.clear()
        children.add(StyledText.toStyled(textProperty.value, size,colourProperty.value))
    }

    init {
        textProperty.addListener { _, oldValue, newValue ->
            if (oldValue != newValue) paint()
        }
        colourProperty.addListener { _, oldValue, newValue ->
            if (oldValue != newValue) paint()
        }
        if (Config.singleton().debug)
            this.border = AppColours.borderTest()
        this.onMouseClicked = { e ->
            if (e.isAltDown && e.isShiftDown)
                EventQueue.append(type = EventType.UI_EVENT, name = "suggestText", sourceItem = item)
        }
        paint()
    }
}