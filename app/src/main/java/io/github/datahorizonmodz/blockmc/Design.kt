// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val forestDark = darkColorScheme(
    primary=Color(0xFF9FE5B2), onPrimary=Color(0xFF12291C),
    secondary=Color(0xFFE8BD83), onSecondary=Color(0xFF302416),
    background=Color(0xFF101712), onBackground=Color(0xFFF0F5EF),
    surface=Color(0xFF19251E), onSurface=Color(0xFFE8EFE7),
    surfaceVariant=Color(0xFF24352A), onSurfaceVariant=Color(0xFFB8CABC),
    outline=Color(0xFF6C8473), error=Color(0xFFF4A398)
)
internal val forestLight = lightColorScheme(
    primary=Color(0xFF21603E), onPrimary=Color.White,
    secondary=Color(0xFF78511D), onSecondary=Color.White,
    background=Color(0xFFF5F7F0), onBackground=Color(0xFF18281E),
    surface=Color(0xFFFDFDF8), onSurface=Color(0xFF18281E),
    surfaceVariant=Color(0xFFE2ECDF), onSurfaceVariant=Color(0xFF3C5342),
    outline=Color(0xFF758677), error=Color(0xFF962B21)
)
@Composable internal fun SectionLabel(s:String) {
    Text(s.uppercase(java.util.Locale.ROOT), fontSize=12.sp, letterSpacing=1.5.sp,
        fontWeight=FontWeight.SemiBold, color=MaterialTheme.colorScheme.primary)
}
@Composable internal fun IntroText(title:String, body:String) {
    Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text(title, style=MaterialTheme.typography.headlineSmall, fontWeight=FontWeight.Bold)
        Text(body, style=MaterialTheme.typography.bodyMedium, color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable internal fun Panel(content:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
        .border(1.dp,MaterialTheme.colorScheme.outline.copy(alpha=.28f),shape).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp), content=content)
}
@Composable internal fun PairLine(name:String,value:String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.Top) {
        Text(name,Modifier.weight(0.9f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,Modifier.weight(1.2f),style=MaterialTheme.typography.bodyMedium)
    }
}
@Composable internal fun TopLine(title:String, back:(()->Unit)?=null, trailing:@Composable RowScope.()->Unit={}) {
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp).heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically) {
        if(back!=null) TextButton(onClick=back,modifier=Modifier.defaultMinSize(minWidth=48.dp,minHeight=48.dp)) { Text("Kembali") }
        Text(title,Modifier.weight(1f).padding(horizontal=6.dp),style=MaterialTheme.typography.titleLarge,
            fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        trailing()
    }
}
@Composable internal fun Choice(s:String, active:Boolean, action:()->Unit) {
    FilterChip(selected=active,onClick=action,label={Text(s)},modifier=Modifier.heightIn(min=48.dp))
}
