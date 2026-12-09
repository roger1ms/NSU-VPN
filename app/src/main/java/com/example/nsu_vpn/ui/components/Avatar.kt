package com.example.nsu_vpn.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.nsu_vpn.R

@Composable
fun Avatar(photo: Bitmap?, description: String, modifier: Modifier = Modifier) {
    if (photo == null) {
        Image(
            painter = painterResource(R.drawable.user),
            contentDescription = description,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    } else {
        Image(
            bitmap = photo.asImageBitmap(),
            contentDescription = description,
            modifier = modifier.clip(CircleShape),
            contentScale = ContentScale.Crop
        )
    }
}
