package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.model.PaymentGatewayItem
import com.example.ui.theme.AppFontFamily
import com.example.ui.theme.ObsidianPalette
import com.example.ui.viewmodel.WalletUiState
import com.example.util.NetworkErrorMapper
import com.example.util.PersianUtils
import java.text.NumberFormat
import java.util.Locale

/**
 * Formats ASCII digit strings like "20000" into Persian thousand-separated strings ("۲۰,۰۰۰")
 * with monotonic cursor offset mapping for smooth typing and deletion.
 */
class PersianThousandSeparatorTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val sb = StringBuilder(raw.length + raw.length / 3)
        val origToTrans = IntArray(raw.length + 1)
        val transToOrigList = ArrayList<Int>(raw.length + 6)

        origToTrans[0] = 0
        for (i in raw.indices) {
            val ch = raw[i]
            val persian = if (ch in '0'..'9') ('۰' + (ch - '0')) else ch
            sb.append(persian)
            transToOrigList.add(i)

            val remaining = raw.length - 1 - i
            if (remaining > 0 && remaining % 3 == 0) {
                sb.append(',')
                transToOrigList.add(i + 1)
            }
            origToTrans[i + 1] = sb.length
        }
        transToOrigList.add(raw.length)

        val transLen = sb.length
        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return origToTrans[offset.coerceIn(0, raw.length)]
            }

            override fun transformedToOriginal(offset: Int): Int {
                return transToOrigList[offset.coerceIn(0, transLen)]
            }
        }
        return TransformedText(AnnotatedString(sb.toString()), offsetMapping)
    }
}

/** Displays ASCII digits using Persian glyphs in Vazir without shifting cursor offsets. */
class PersianDigitsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val mapped = PersianUtils.toPersianDigits(text.text)
        return TransformedText(AnnotatedString(mapped), OffsetMapping.Identity)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WalletChargeSheet(
    state: WalletUiState,
    palette: ObsidianPalette,
    onStartTopUp: (amountToman: Long, gatewayType: String) -> Unit,
    onDismiss: () -> Unit,
    onReLogin: () -> Unit = {}
) {
    if (!state.isChargeSheetOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presetAmounts = remember { listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L) }
    val gateways = remember(state.gateways) {
        state.gateways.ifEmpty { listOf(PaymentGatewayItem(gatewayType = "SAYAN", label = "درگاه بانکی سایان")) }
    }

    var amountInput by rememberSaveable { mutableStateOf("20000") }
    var selectedGateway by rememberSaveable(gateways) {
        mutableStateOf(gateways.first().gatewayType)
    }

    val parsedAmount = amountInput.toLongOrNull() ?: 0L
    val thousandTransformation = remember { PersianThousandSeparatorTransformation() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) Color(0xFF101829) else Color.White,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "افزایش موجودی کیف پول",
                    color = palette.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن", tint = palette.textMuted)
                }
            }

            Text(
                text = "مبلغ مورد نظر (به تومان) را انتخاب یا وارد کنید:",
                color = palette.textSecondary,
                fontSize = 12.5.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                presetAmounts.forEach { preset ->
                    val selected = parsedAmount == preset
                    val label = "${PersianUtils.toPersianDigits(NumberFormat.getNumberInstance(Locale.US).format(preset))} تومان"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) palette.sapphireAccent.copy(alpha = 0.24f) else palette.glassFill,
                        border = BorderStroke(
                            1.dp,
                            if (selected) palette.sapphireAccent else palette.glassBorderTop
                        ),
                        modifier = Modifier.clickable { amountInput = preset.toString() }
                    ) {
                        Text(
                            text = label,
                            color = if (selected) palette.textPrimary else palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "مبلغ دلخواه (تومان):",
                color = palette.textMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { raw ->
                        val latinDigits = raw.mapNotNull { ch ->
                            when (ch) {
                                in '0'..'9' -> ch
                                in '۰'..'۹' -> ('0' + (ch - '۰'))
                                in '٠'..'٩' -> ('0' + (ch - '٠'))
                                else -> null
                            }
                        }.joinToString("").trimStart('0')
                        if (latinDigits.length <= 8) amountInput = latinDigits
                    },
                    singleLine = true,
                    visualTransformation = thousandTransformation,
                    placeholder = {
                        Text(
                            text = "مثلاً ۲۰,۰۰۰",
                            fontFamily = AppFontFamily,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = AppFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.sapphireAccent,
                        unfocusedBorderColor = palette.glassBorderTop,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (parsedAmount > 0L) {
                Text(
                    text = "معادل ${PersianUtils.toPersianDigits(NumberFormat.getNumberInstance(Locale.US).format(parsedAmount))} تومان",
                    color = palette.cyanAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "انتخاب درگاه پرداخت:",
                color = palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                gateways.forEach { gw ->
                    val active = gw.gatewayType == selectedGateway
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) palette.cyanAccent.copy(alpha = 0.2f) else palette.glassFill,
                        border = BorderStroke(
                            1.dp,
                            if (active) palette.cyanAccent else palette.glassBorderTop
                        ),
                        modifier = Modifier.clickable { selectedGateway = gw.gatewayType }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalance,
                                contentDescription = null,
                                tint = if (active) palette.cyanAccent else palette.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = gw.label.ifBlank { gw.gatewayType },
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (!state.chargeError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.danger.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = state.chargeError,
                            color = palette.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.isSessionExpired) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.danger,
                                modifier = Modifier.clickable(onClick = onReLogin)
                            ) {
                                Text(
                                    text = "ورود مجدد",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { onStartTopUp(parsedAmount, selectedGateway) },
                enabled = !state.isCreatingPayment && parsedAmount >= 1_000L,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.sapphireAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (state.isCreatingPayment) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "پرداخت در مرورگر داخلی",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Hosted in its own full-screen Dialog window with SOFT_INPUT_ADJUST_RESIZE and direct
 * WebView touch/scroll ownership so Shaparak forms scroll smoothly and never fight Compose.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPaymentBrowserModal(
    url: String?,
    palette: ObsidianPalette,
    onPaymentFinished: (success: Boolean?) -> Unit
) {
    val startUrl = url?.takeIf { it.isNotBlank() } ?: return

    Dialog(
        onDismissRequest = { onPaymentFinished(null) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            @Suppress("DEPRECATION")
            dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        var progress by remember { mutableIntStateOf(15) }
        var pageTitle by remember { mutableStateOf("درگاه پرداخت بانکی") }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var handledResult by remember(startUrl) { mutableStateOf(false) }
        var pageError by remember(startUrl) { mutableStateOf<String?>(null) }

        fun mapWebError(errorCode: Int): String = when (errorCode) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT -> "اتصال به درگاه پرداخت برقرار نشد؛ اینترنت یا فیلترشکن را بررسی کنید."
            WebViewClient.ERROR_TIMEOUT -> "پاسخ درگاه پرداخت بیش از حد طول کشید؛ لطفاً دوباره تلاش کنید."
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "خطای امنیت ارتباط با درگاه؛ اگر فیلترشکن روشن است آن را خاموش کنید."
            else -> "بارگذاری صفحه پرداخت با خطا مواجه شد؛ لطفاً دوباره تلاش کنید."
        }

        fun checkCompletionUrl(currentUrl: String?) {
            if (handledResult || currentUrl.isNullOrBlank()) return
            if (currentUrl.contains("payment_state")) {
                handledResult = true
                val success = when {
                    currentUrl.contains("state=success", ignoreCase = true) -> true
                    currentUrl.contains("state=fail", ignoreCase = true) -> false
                    else -> null
                }
                onPaymentFinished(success)
            }
        }

        BackHandler {
            val view = webViewRef
            if (view != null && view.canGoBack()) {
                view.goBack()
            } else {
                onPaymentFinished(null)
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                webViewRef?.apply {
                    stopLoading()
                    destroy()
                }
                webViewRef = null
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (palette.isDark) Color(0xFF0A0F1A) else Color.White)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { onPaymentFinished(null) }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "بستن درگاه",
                        tint = palette.textPrimary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = palette.greenLive,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = pageTitle,
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "پرداخت امن داخل برنامه",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.width(42.dp))
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = palette.cyanAccent,
                    trackColor = palette.glassFill,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
                            isVerticalScrollBarEnabled = true
                            isHorizontalScrollBarEnabled = false
                            overScrollMode = View.OVER_SCROLL_ALWAYS
                            isNestedScrollingEnabled = false
                            isFocusable = true
                            isFocusableInTouchMode = true

                            val cookies = CookieManager.getInstance()
                            cookies.setAcceptCookie(true)
                            cookies.setAcceptThirdPartyCookies(this, true)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = false
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) {
                                        pageTitle = title
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString() ?: return false
                                    checkCompletionUrl(target)
                                    if (handledResult) return true
                                    return !target.startsWith("http://") && !target.startsWith("https://")
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    currentUrl: String?,
                                    favicon: Bitmap?
                                ) {
                                    pageError = null
                                    checkCompletionUrl(currentUrl)
                                }

                                override fun onPageFinished(view: WebView?, currentUrl: String?) {
                                    checkCompletionUrl(currentUrl)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        pageError = mapWebError(error?.errorCode ?: WebViewClient.ERROR_UNKNOWN)
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 200) >= 400) {
                                        pageError = NetworkErrorMapper.fromHttpStatus(
                                            code = errorResponse!!.statusCode,
                                            rawErrorBody = null,
                                            fallback = "صفحه درگاه پرداخت در دسترس نیست."
                                        ).message
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?
                                ) {
                                    handler?.cancel()
                                    pageError = "گواهی امنیتی درگاه پرداخت تأیید نشد؛ اگر فیلترشکن روشن است آن را خاموش کرده و دوباره تلاش کنید."
                                }
                            }

                            loadUrl(startUrl)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                pageError?.let { errorMsg ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (palette.isDark) Color(0xFF0A0F1A) else Color.White)
                            .padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "خطا در باز کردن درگاه پرداخت",
                            color = palette.textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMsg,
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                pageError = null
                                progress = 15
                                val view = webViewRef
                                if (view != null) {
                                    view.loadUrl(view.url ?: startUrl)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.sapphireAccent),
                            modifier = Modifier.fillMaxWidth(0.75f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("بارگذاری مجدد", fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.glassFill,
                            border = BorderStroke(1.dp, palette.glassBorderTop),
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .clickable { onPaymentFinished(null) }
                        ) {
                            Text(
                                text = "بستن و بازگشت",
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
