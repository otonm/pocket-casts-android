package au.com.shiftyjelly.pocketcasts.profile.cloud

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.widget.ProgressBar
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withMatrix
import au.com.shiftyjelly.pocketcasts.compose.components.TextH50
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

data class AddFileColour(val tintColorIndex: Int, val color: Int, val lockable: Boolean)

@Composable
internal fun AddFileImageButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                .padding(vertical = 6.dp)
                .clip(RoundedCornerShape(4.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            TextH50(
                text = text,
                color = MaterialTheme.theme.colors.primaryInteractive01,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun AddFileColourPicker(
    colours: List<AddFileColour>,
    imageItem: Bitmap?,
    selectedIndex: Int,
    onColourClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedRadius = with(LocalDensity.current) { 15.dp.roundToPx().toFloat() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 30.dp),
    ) {
        val items = listOf<AddFileColour?>(null) + colours
        items.forEachIndexed { index, colour ->
            val isHidden = colour == null && imageItem == null
            Box(
                modifier = Modifier
                    .padding(7.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .then(
                        if (isHidden) {
                            Modifier
                        } else {
                            Modifier.clickable(interactionSource = null, indication = null) { onColourClick(index) }
                        },
                    ),
            ) {
                if (!isHidden) {
                    Box(Modifier.fillMaxSize().background(colour?.let { Color(it.color) } ?: MaterialTheme.theme.colors.support05, CircleShape))
                    if (colour == null && imageItem != null) {
                        BitmapImage(imageItem, crop = true, modifier = Modifier.fillMaxSize())
                    }
                    if (index == selectedIndex) {
                        Box(
                            Modifier
                                .padding(7.dp)
                                .fillMaxSize()
                                .background(Color(0xAAFFFFFF), RoundedCornerShape(selectedRadius)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BitmapImage(bitmap: Bitmap, crop: Boolean, modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val drawable = remember(bitmap, resources) { BitmapDrawable(resources, bitmap) }
    Spacer(
        modifier = modifier.drawBehind {
            val width = drawable.intrinsicWidth.toFloat()
            val height = drawable.intrinsicHeight.toFloat()
            val matrix = Matrix()
            if (crop) {
                val scale = maxOf(size.width / width, size.height / height)
                matrix.setScale(scale, scale)
                matrix.postTranslate(Math.round((size.width - width * scale) * 0.5f).toFloat(), Math.round((size.height - height * scale) * 0.5f).toFloat())
            } else {
                matrix.setRectToRect(RectF(0f, 0f, width, height), RectF(0f, 0f, size.width, size.height), Matrix.ScaleToFit.CENTER)
            }
            drawable.setBounds(0, 0, width.toInt(), height.toInt())
            drawIntoCanvas { canvas -> canvas.nativeCanvas.withMatrix(matrix) { drawable.draw(this) } }
        },
    )
}

@Composable
internal fun AddFileImage(
    fileTint: Int?,
    isArtworkVisible: Boolean,
    artwork: Bitmap?,
    isLoading: Boolean,
    onImageClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(LR.string.profile_file)
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(160.dp)) {
        Icon(
            painter = painterResource(IR.drawable.ic_uploadedfile),
            contentDescription = description,
            tint = fileTint?.let(::Color) ?: Color.Unspecified,
            modifier = Modifier
                .size(160.dp)
                .then(if (onImageClick != null) Modifier.clickable(interactionSource = null, indication = null, onClick = onImageClick) else Modifier),
        )
        if (isArtworkVisible) {
            if (artwork != null) {
                BitmapImage(artwork, crop = false, modifier = Modifier.size(160.dp).semantics { contentDescription = description })
            } else {
                Image(painter = painterResource(IR.drawable.defaultartwork), contentDescription = description, modifier = Modifier.size(160.dp))
            }
        }
        if (isLoading) {
            val loadingDescription = stringResource(LR.string.loading)
            AndroidView(
                modifier = Modifier.semantics { contentDescription = loadingDescription },
                factory = ::ProgressBar,
            )
        }
    }
}
