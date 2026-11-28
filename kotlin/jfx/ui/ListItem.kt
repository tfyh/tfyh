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

import javafx.geometry.Insets
import javafx.scene.Cursor
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.input.MouseButton
import javafx.scene.layout.*
import javafx.scene.paint.Paint
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts

data class ListItem (
    val uid: String,
    val icon: Image,
    val text: String,
    val providedByItem: Item,
    val evenRow: Boolean = false,
    val headerRow: Boolean = false,
    var visible: Boolean = true,
    val endIcon: Image
) {

    fun build(): Pane {
        val backgroundDefault =
            if (headerRow) Background(
                    BackgroundFill(
                        Paint.valueOf(AppColours.hex(AppColours.background_form_input_hover)),
                        CornerRadii(3.0), null
                    )
                )
            else if (evenRow)
                Background(BackgroundFill(Paint.valueOf(AppColours.hex(AppColours.background_table_even_rows)),
                    CornerRadii(3.0), null))
            else
                AppColours.backgroundTransparent()
        val border = if (headerRow) AppColours.borderSolid(AppDimensions.SMALL_SPACING, "FFFFFFFF") else AppColours.borderNone()
        if (visible) {
            val imageView = ImageView(icon).apply {
                fitWidth = 24.0 * ViewBuilder.fontZoom
                isPreserveRatio = true
            }
            val spacer = Region()
            HBox.setHgrow(spacer, Priority.ALWAYS)
            val endImageView = ImageView(endIcon).apply {
                fitWidth = 24.0 * ViewBuilder.fontZoom
                isPreserveRatio = true
            }
            val appLabel = if (headerRow) appLabel(text, providedByItem, AppFonts.h3, AppColours.text_h1_h3)
                            else appLabel(text, providedByItem, AppFonts.p)
            val listItem = HBox(AppDimensions.REGULAR_SPACING, imageView, appLabel, spacer, endImageView).apply {
                background = backgroundDefault
                this.border = border
                onMouseEntered = { background = AppColours.background(AppColours.background_form_input_hover) }
                onMouseExited = { background = backgroundDefault }
                if (headerRow)
                    onMouseClicked = { event ->
                        if (event.button.equals(MouseButton.PRIMARY)) {
                            EventQueue.append(type = EventType.UI_EVENT,
                                name = "collapse", uid = uid, sourceItem = providedByItem)
                        }
                    }
                else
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
                cursor = Cursor.HAND
                padding =
                    Insets(AppDimensions.SMALL_SPACING, AppDimensions.SMALL_SPACING, 0.0, AppDimensions.SMALL_SPACING)
            }
            return listItem
        }
        return Pane()
    }
}



