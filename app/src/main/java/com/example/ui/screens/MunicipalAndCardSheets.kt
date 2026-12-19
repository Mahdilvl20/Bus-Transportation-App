package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.ObsidianPalette
import com.example.ui.viewmodel.BusUiState
import com.example.ui.viewmodel.WalletUiState
import com.example.util.MunicipalContentFilter
import com.example.util.PersianUtils

@Composable
fun NotificationsCenterDialog(
    busState: BusUiState,
    walletState: WalletUiState,
    palette: ObsidianPalette,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            GlassSurface(
                palette = palette,
                cornerRadius = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (palette.isDark) Color(0xEE0D1526) else Color(0xFAFFFFFF)
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = palette.cyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "اعلان‌ها و ساعت خدمات شهری",
                                color = palette.textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "بستن",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(onClick = onDismiss)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        val noticeMsg = busState.notice?.takeIf { it.isActive }?.notice
                        if (!noticeMsg.isNullOrBlank()) {
                            item {
                                NotificationCardItem(
                                    badge = "پیام مدیریت ترافیک",
                                    text = noticeMsg,
                                    accent = palette.amberAccent,
                                    palette = palette
                                )
                            }
                        }

                        if (busState.armedAlertKeys.isNotEmpty()) {
                            item {
                                NotificationCardItem(
                                    badge = "هشدار رسیدن اتوبوس",
                                    text = "${PersianUtils.toPersianDigits(busState.armedAlertKeys.size)} هشدار رسیدن اتوبوس (۲ دقیقه مانده) برای شما فعال است.",
                                    accent = palette.greenLive,
                                    palette = palette
                                )
                            }
                        }

                        if (walletState.municipalNotifications.isNotEmpty()) {
                            items(walletState.municipalNotifications, key = { it.id }) { item ->
                                val txt = item.text.orEmpty()
                                val isTransit = MunicipalContentFilter.isTransitNotice(txt)
                                NotificationCardItem(
                                    badge = if (isTransit) "ساعت فعالیت حمل‌ونقل" else "اطلاعیه شهرداری",
                                    text = txt,
                                    accent = if (isTransit) palette.cyanAccent else palette.sapphireAccent,
                                    palette = palette
                                )
                            }
                        } else if (noticeMsg.isNullOrBlank() && busState.armedAlertKeys.isEmpty()) {
                            item {
                                Text(
                                    text = "در حال حاضر اطلاعیه فعالی ثبت نشده است. فعالیت ناوگان اتوبوسرانی در جریان است.",
                                    color = palette.textMuted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.sapphireAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("متوجه شدم", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCardItem(
    badge: String,
    text: String,
    accent: Color,
    palette: ObsidianPalette
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badge,
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = text,
                color = palette.textPrimary,
                fontSize = 12.sp,
                lineHeight = 19.sp
            )
        }
    }
}
