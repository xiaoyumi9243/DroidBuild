package com.xiaoyumi.droidbuild.ai

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R

/**
 * The AI glyph, drawn from res/drawable/ic_ai.xml (stroke-only vector) so it inherits the
 * theme tint in light and dark mode alike.
 */
@Composable
fun AiSparkIcon(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        painter = painterResource(R.drawable.ic_ai),
        contentDescription = null,
        modifier = modifier,
        tint = tint,
    )
}

/** Small variant used inside toolbars and list rows. */
@Composable
fun AiSparkBadge(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    AiSparkIcon(modifier = modifier.size(18.dp), tint = tint)
}
