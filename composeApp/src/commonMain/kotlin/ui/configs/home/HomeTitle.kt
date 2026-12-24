package ui.configs.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import biblebible.composeapp.generated.resources.BibleBible_ico_iv
import biblebible.composeapp.generated.resources.Res
import data.config.CloudSessionManager
import org.jetbrains.compose.resources.painterResource
import ui.BibleTheme

@Composable
internal fun HomeTitle(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(Res.drawable.BibleBible_ico_iv),
            contentDescription = "BibleBible",
            modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(30.dp))
        )
        val colors = BibleTheme.colors
        val twoTone = CloudSessionManager.homeTitleTwoToneEnabled
        Text(
            modifier = Modifier.padding(start = 6.dp, top = 6.dp),
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.onTopBar)) {
                    append("Bible")
                }
                withStyle(SpanStyle(color = if (twoTone) colors.gold else colors.onTopBar)) {
                    append("Bible")
                }
            },
            style = TextStyle(
                fontFamily = MaterialTheme.typography.h1.fontFamily,
                letterSpacing = 3.1.sp,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Visible,
        )
    }
}