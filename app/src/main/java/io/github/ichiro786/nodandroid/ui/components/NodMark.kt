@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star

/** Ornamental badge for task categories and initials, never used as the Nod logo. */
internal val NodCookie: RoundedPolygon = RoundedPolygon.star(
    numVerticesPerRadius = NodWaves, radius = .548f, innerRadius = .399f,
    rounding = CornerRounding(.0784f), innerRounding = CornerRounding(.0609f), centerX = .5f, centerY = .5f,
)

internal const val NodWaves = 9

/** Nod's outline behind an icon or a letter. */
@Composable
internal fun nodShape(): Shape = NodCookie.toShape()

@Composable
internal fun NodLoading(modifier: Modifier = Modifier) =
    NodAvatar(io.github.ichiro786.nodandroid.data.NodState.Thinking, modifier.clearAndSetSemantics { })
