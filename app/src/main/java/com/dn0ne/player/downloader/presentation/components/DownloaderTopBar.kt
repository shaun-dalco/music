package com.dn0ne.player.downloader.presentation.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.dn0ne.player.R

/** @param onBackClick null on the main page of the section, which has nothing to go back to */
@Composable
fun BoxScope.DownloaderTopBar(
    title: String,
    collapseFraction: Float,
    onBackClick: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {}
) {
    if (onBackClick == null) {
        Text(
            text = title,
            fontSize = lerp(
                MaterialTheme.typography.headlineSmall.fontSize,
                MaterialTheme.typography.headlineLarge.fontSize,
                collapseFraction
            ),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 20.dp, end = 72.dp, bottom = 8.dp)
        )
    } else {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBackIosNew,
                contentDescription = stringResource(R.string.back)
            )
        }

        Text(
            text = title,
            fontSize = lerp(
                MaterialTheme.typography.titleLarge.fontSize,
                MaterialTheme.typography.displaySmall.fontSize,
                collapseFraction
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 72.dp)
        )
    }

    Row(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        content = actions
    )
}
