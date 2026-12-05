package com.m57.hermescontrol.ui.landing

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.landing_action_auth_login
import com.m57.hermescontrol.generated.resources.landing_subtitle
import com.m57.hermescontrol.generated.resources.landing_title
import com.m57.hermescontrol.theme.Spacing
import org.jetbrains.compose.resources.stringResource

@Composable
fun LandingScreen(
    onAuthLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Content taller than the viewport must scroll, not compress: at a large font scale the
            // title alone is 90 sp, and a squeezed child draws clipped text rather than a problem
            // anyone can see coming.
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero mark — the "spire" ImageVector (see HermesIcons). Drawn with
            // Image, not Icon: the hero tier bakes its facet colours into the
            // paths, and Icon's tint would flatten them into one colour.
            Box(
                modifier =
                    Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    imageVector = HermesIcons.Spire,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(Res.string.landing_title),
                style =
                    MaterialTheme.typography.displayMedium.copy(
                        color = MaterialTheme.colorScheme.onBackground,
                    ),
                textAlign = TextAlign.Center,
            )

            Text(
                text = stringResource(Res.string.landing_subtitle),
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = onAuthLogin,
                // A minimum, not a height: the label is titleMedium, which doubles with the scale.
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    text = stringResource(Res.string.landing_action_auth_login),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
