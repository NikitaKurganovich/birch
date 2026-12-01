package birch.showcase.views

import androidx.compose.runtime.Composable
import birch.core.image.ContentScale
import birch.core.image.ImageSource
import birch.core.ui.Alignment
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.size
import birch.core.widgets.Column
import birch.core.widgets.Image
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text

/** Embedded 8x8 checker PNG (red/blue) — no files or network needed. */
private val SAMPLE_PNG: ByteArray = byteArrayOf(
    (137).toByte(), 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 8, 0, 0, 0, 8, 8, 6, 0, 0, 0, (196).toByte(), 15, (190).toByte(), (139).toByte(), 0, 0, 0, 28, 73, 68, 65, 84, 120, (156).toByte(), 99, 56, (161).toByte(), (161).toByte(), (241).toByte(), 95, (195).toByte(), (230).toByte(), (196).toByte(), 127, 92, 52, 3, 62, 73, 16, (205).toByte(), 48, 44, 76, 0, 0, 10, (194).toByte(), (136).toByte(), 65, 112, 30, (137).toByte(), (241).toByte(), 0, 0, 0, 0, 73, 69, 78, 68, (174).toByte(), 66, 96, (130).toByte(),
)

/**
 * Image support showcase: native image view per platform; local file, byte
 * array, and remote link sources; `ContentScale`; accessibility label.
 */
@Composable
public fun ImageDemo() {
    Column(
        modifier = Modifier,
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Images — native view, local / bytes / remote")

        Section("Embedded byte array") {
            Row(arrangement = Arrangement.spacedBy(12.dp), alignment = Alignment.Center) {
                Image(
                    source = ImageSource.Bytes(SAMPLE_PNG),
                    modifier = Modifier.size(64.dp, 64.dp),
                    contentScale = ContentScale.Fit,
                    contentDescription = "8x8 red/blue checker",
                )
                Image(
                    source = ImageSource.Bytes(SAMPLE_PNG),
                    modifier = Modifier.size(96.dp, 48.dp),
                    contentScale = ContentScale.Crop,
                    contentDescription = "cropped checker",
                )
                Image(
                    source = ImageSource.Bytes(SAMPLE_PNG),
                    modifier = Modifier.size(96.dp, 48.dp),
                    contentScale = ContentScale.FillBounds,
                    contentDescription = "stretched checker",
                )
            }
        }

        Section("Local file") {
            Image(
                source = ImageSource.LocalFile("sample.webp"),
                modifier = Modifier.size(96.dp, 96.dp),
                contentDescription = "local sample.webp if present",
            )
        }

        Section("Remote link (custom ImageNetworkEngine pluggable)") {
            Image(
                source = ImageSource.Remote("https://t4.ftcdn.net/jpg/08/03/03/03/360_F_803030310_pc6jM9cLb97XQX1JeIo2c8AKIgFFat9u.webp", headers = emptyMap()),
                modifier = Modifier.size(120.dp, 120.dp),
                contentScale = ContentScale.Crop,
                contentDescription = "remote image",
            )
        }

        Spacer(Modifier.size(1.dp, 1.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(arrangement = Arrangement.spacedBy(6.dp)) {
        Text(title)
        content()
    }
}
