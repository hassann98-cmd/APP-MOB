package ir.jluxe.admin

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ir.jluxe.admin.app.JLuxeAdminApp

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    // با لمس نوتیف سفارش جدید پر می‌شه (چه اپ بسته بود چه باز، به ترتیب از onCreate یا
    // onNewIntent) تا JLuxeAdminRoot بتونه صفحه‌ی جزئیات همون سفارش رو مستقیم باز کنه.
    private var pendingOrderId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        pendingOrderId = extractOrderId(intent)
        // قبلاً اینجا "application as JLuxeAdminApp" بود؛ JLuxeAdminApp یک
        // @Composable fun بود نه کلاس Application، پس این کست اصلاً معنی نداشت.
        // حالا از کلاس واقعی JLuxeAdminApplication استفاده می‌کنیم.
        val app = application as JLuxeAdminApplication
        setContent {
            JLuxeAdminApp(
                repository = app.repository,
                pendingOrderId = pendingOrderId,
                onOrderIdConsumed = { pendingOrderId = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingOrderId = extractOrderId(intent)
    }

    private fun extractOrderId(intent: Intent?): Long? =
        intent?.getLongExtra(EXTRA_ORDER_ID, -1L)?.takeIf { it > 0 }

    companion object {
        const val EXTRA_ORDER_ID = "order_id"
    }
}
