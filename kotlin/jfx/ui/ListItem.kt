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

import javafx.beans.property.SimpleBooleanProperty
import javafx.beans.property.SimpleObjectProperty
import javafx.geometry.Insets
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.input.MouseButton
import javafx.scene.layout.*
import javafx.scene.paint.Color
import javafx.scene.paint.Paint
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppDrawables
import org.tfyh.jfx.design.AppFonts

data class ListItem (
    val uid: String,
    val frontIcon: Image,
    val initialText: String,
    val providedByItem: Item,
    val evenRow: Boolean = false,
    val headerRow: Boolean = false,
    val endIcon: Image,
    val boxWidth: Double
) {

    class ListItemBox(val uid: String, val listItem: ListItem, boxSpacing: Double): HBox(boxSpacing) {
        fun listItem() = listItem
    }

    // the relative size of the front and end item compared to the font size
    private val iconZoom = 1.15

    private val simple = (Config.singleton().uiComplexity == 1)
    var listItemBox = ListItemBox(uid, this, AppDimensions.SMALL_SPACING)
    private val listItemText =
        if (headerRow) AppLabel(initialText, providedByItem, AppFonts.h3.size, AppColours.text_h1_h3)
        else AppLabel(initialText, providedByItem)
    var disabledBox: SimpleBooleanProperty = SimpleBooleanProperty(false)
    var textColour: SimpleObjectProperty<Color?> = SimpleObjectProperty()
    var hoverBorder: SimpleObjectProperty<Border> = SimpleObjectProperty(AppColours.borderListItemHover())

    fun listItemText() = listItemText

    fun build(): Pane {
        val backgroundDefault =
            if (headerRow) Background(
                    BackgroundFill(
                        Paint.valueOf(AppColours.hex(AppColours.background_form_input_hover)),
                        CornerRadii(AppDimensions.SMALL_SPACING), null
                    )
                )
            else
                AppColours.background(if (evenRow) AppColours.background_table_even_rows
                    else AppColours.background_body)

        val imageView = if (frontIcon == AppDrawables.emptyImage) null
            else ImageView(frontIcon).apply {
                                fitWidth = AppDimensions.P_FONT_SIZE * ViewBuilder.fontZoom * iconZoom
                                isPreserveRatio = true
                            }
        val spacer = Region()
        HBox.setHgrow(spacer, Priority.ALWAYS)
        val endImageView = if (frontIcon == AppDrawables.emptyImage) null
            else ImageView(endIcon).apply {
                                fitWidth = AppDimensions.P_FONT_SIZE * ViewBuilder.fontZoom * iconZoom
                                isPreserveRatio = true
                            }

        listItemText.colourProperty().bindBidirectional(textColour)
        if (imageView != null) listItemBox.children.add(imageView)
        listItemBox.children.add(listItemText)
        listItemBox.children.add(spacer)
        if (endImageView != null) listItemBox.children.add(endImageView)

        listItemBox.apply {
            background = backgroundDefault
            this.border = AppColours.borderListItem()
            onMouseEntered = {
                this.border = AppColours.borderListItemHover()
                if (!simple)
                    background = AppColours.background(AppColours.background_form_input_hover)
            }
            onMouseExited = {
                this.border = AppColours.borderListItem()
                if (!simple)
                    background = backgroundDefault
            }
            if (headerRow)
                onMouseClicked = { event ->
                    if (event.button.equals(MouseButton.PRIMARY)) {
                        EventQueue.append(type = EventType.UI_EVENT,
                            name = "collapse", uid = uid, sourceItem = providedByItem)
                    }
                }
            else if (!disabledBox.value)
                onMouseClicked = { event ->
                    val name = if (event.button.equals(MouseButton.PRIMARY)) {
                        when (event.clickCount) {
                            1 -> "click"
                            2 -> "doubleClick"
                            else -> ""
                        }
                    } else {
                        if (event.button.equals(MouseButton.SECONDARY)) "rightClick"
                        else ""
                    }
                    if (name.isNotEmpty())
                        EventQueue.append(type = EventType.UI_EVENT,
                            name = name, uid = uid, sourceItem = providedByItem)
                }
            padding = Insets(AppDimensions.SMALL_SPACING)
            prefWidth = boxWidth
        }
        return listItemBox
    }
}



