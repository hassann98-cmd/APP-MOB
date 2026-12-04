package ir.jluxe.admin.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.jluxe.admin.R
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.ui.JLuxeAdminRoot
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.theme.JLuxeAdminTheme
import kotlinx.coroutines.delay

@Composable
fun JLuxeAdminApp(repository: AdminRepository, pendingOrderId: Long? = null, onOrderIdConsumed: () -> Unit = {}) {
    JLuxeAdminTheme {
        val viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory(repository))
        var showSplash by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            delay(1200)
            showSplash = false
        }

        // نکته: قبلاً یک تابع AnimatedContent(...) خالی و بدون بدنه اینجا تعریف شده بود
        // که همین اسم androidx.compose.animation.AnimatedContent واقعی رو shadow می‌کرد
        // و در نتیجه هیچ‌چیزی رندر نمی‌شد. حذفش کردم تا نسخه‌ی واقعی Compose استفاده بشه.
        AnimatedContent(
            targetState = showSplash,
            transitionSpec = {
                fadeIn(animationSpec = tween(600)) togetherWith
                    fadeOut(animationSpec = tween(400))
            },
            label = "splash_transition"
        ) { isSplash ->
            if (isSplash) {
                SplashScreen()
            } else {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JLuxeAdminRoot(
                        repository = repository,
                        viewModel = viewModel,
                        pendingOrderId = pendingOrderId,
                        onOrderIdConsumed = onOrderIdConsumed
                    )
                }
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    // استفاده از Animatable استاندارد
    val scale = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .scale(scale.value) // استفاده از مقدار انیمیت
            )

            Text(
                text = "JLuxe Admin",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onPrimary
            )

            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 4.dp
            )
        }
    }
}
