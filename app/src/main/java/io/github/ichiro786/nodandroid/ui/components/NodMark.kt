@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star

/**
 * The outline of Nod's official mark. Material's Cookie9Sided has nine shallow bumps; the mark's nine waves are twice
 * as deep: the edge swings evenly between .82 and 1 of the radius. Centred on its middle, not its bounding box, so it
 * can turn in place, and it fills the unit square Material's own shapes use, so it morphs into them.
 */
internal val NodCookie: RoundedPolygon = RoundedPolygon.star(
    numVerticesPerRadius = NodWaves, radius = .548f, innerRadius = .399f,
    rounding = CornerRounding(.0784f), innerRounding = CornerRounding(.0609f), centerX = .5f, centerY = .5f,
)

internal const val NodWaves = 9

/** Nod's outline behind an icon or a letter. */
@Composable
internal fun nodShape(): Shape = NodCookie.toShape()

private val LoadingShapes = listOf(NodCookie, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny)

/** Waiting, drawn with Nod's own shapes. Say what is being waited for beside it: this has no words. */
@Composable
internal fun NodLoading(modifier: Modifier = Modifier) = LoadingIndicator(modifier.clearAndSetSemantics { }, polygons = LoadingShapes)
