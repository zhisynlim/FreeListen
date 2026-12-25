package com.freelist.feature.profile.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.freelist.domain.model.AccountPlatform
import com.freelist.domain.model.AccountState
import com.freelist.domain.model.QrLoginStatus
import com.freelist.domain.model.SmsCaptcha
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 账号和内容页（二级界面）：分段展示账号登录与本地导入的内容源 */
@Composable
internal fun AccountScreen(
    state: AccountUiState,
    onBack: () -> Unit,
    onOpenPlatform: (AccountPlatform) -> Unit,
    contentViewModel: ContentManagementViewModel = hiltViewModel()
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SettingsTopBar(title = "账号和内容", onBack = onBack)
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = {
                    Text(
                        text = "账号",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selectedTab == 0) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = {
                    Text(
                        text = "内容源",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selectedTab == 1) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            )
        }
        if (selectedTab == 0) {
            AccountTabBody(
                state = state,
                onOpenPlatform = onOpenPlatform,
                modifier = Modifier.weight(1f)
            )
        } else {
            ContentManagementBody(
                viewModel = contentViewModel,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AccountTabBody(
    state: AccountUiState,
    onOpenPlatform: (AccountPlatform) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "登录喜马拉雅或哔哩哔哩账号后，可收听对应的会员 / 个人内容。凭据仅保存在本机，开启「坚果云同步」后可恢复到其他设备。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        AccountPlatform.entries.forEach { platform ->
            val account = state.stateOf(platform)
            PlatformCard(account = account, onClick = { onOpenPlatform(platform) })
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PlatformCard(
    account: AccountState,
    onClick: () -> Unit
) {
    val icon = when (account.platform) {
        AccountPlatform.XIMALAYA -> Icons.Rounded.Headphones
        AccountPlatform.BILIBILI -> Icons.Rounded.SmartDisplay
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                if (account.loggedIn) {
                    AccountAvatar(
                        avatarUrl = account.avatarUrl,
                        fallbackText = account.displayName
                    )
                } else {
                    SettingsIconBubble(icon = icon)
                }
            },
            headlineContent = {
                Text(
                    text = account.platform.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            },
            supportingContent = {
                Text(
                    text = if (account.loggedIn) "${account.displayName} · ${account.methodLabel}"
                    else "未登录 · 点击进入登录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingContent = {
                if (account.loggedIn) {
                    AssistChip(
                        onClick = onClick,
                        label = { Text("已登录", style = MaterialTheme.typography.labelLarge) }
                    )
                } else {
                    Text(
                        text = "登录",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        )
    }
}

/** 喜马拉雅听时卡片：查询剩余听时 / 领取听时奖励 / 听时任务 */
@Composable
internal fun XimalayaWelfareCard(
    welfare: WelfareUiState,
    onQueryQuota: () -> Unit,
    onClaimReward: () -> Unit,
    onQueryTasks: () -> Unit
) {
    SettingsCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "可领取听时",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                if (welfare.isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }

            val quota = welfare.quotaSeconds
            Text(
                text = if (quota != null) "当前可用听时：${formatSeconds(quota)}" else "点击「查询听时」查看当前剩余时长",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row2 {
                Button(
                    onClick = onClaimReward,
                    enabled = !welfare.isBusy,
                    modifier = Modifier.weight(1f)
                ) { Text("领取听时奖励") }
                FilledTonalButton(
                    onClick = onQueryQuota,
                    enabled = !welfare.isBusy,
                    modifier = Modifier.weight(1f)
                ) { Text("查询听时") }
            }
            OutlinedButton(
                onClick = onQueryTasks,
                enabled = !welfare.isBusy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("查看听时任务") }

            SettingsMessageBanner(message = welfare.message, isError = welfare.isError)
        }
    }
}

/** 平台登录界面：账号密码 / 验证码 / 扫码 三种方式 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoginScreen(
    platform: AccountPlatform,
    state: AccountUiState,
    welfare: WelfareUiState,
    viewModel: AccountViewModel,
    onBack: () -> Unit,
    onQueryQuota: () -> Unit,
    onClaimReward: () -> Unit,
    onQueryTasks: () -> Unit
) {
    val account = state.stateOf(platform)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsTopBar(title = "${platform.label}登录", onBack = onBack)

        SettingsMessageBanner(message = state.message, isError = state.isError)

        if (account.loggedIn) {
            LoggedInAccountCard(
                account = account,
                isBusy = state.isBusy,
                onLogout = { viewModel.logout(platform) }
            )
            if (platform == AccountPlatform.XIMALAYA) {
                SettingsSectionHeader(title = "听时奖励", subtitle = "仅登录状态下可用")
                XimalayaWelfareCard(
                    welfare = welfare,
                    onQueryQuota = onQueryQuota,
                    onClaimReward = onClaimReward,
                    onQueryTasks = onQueryTasks
                )
            }
        } else {
            var tabIndex by rememberSaveable(platform) {
                mutableIntStateOf(if (platform == AccountPlatform.XIMALAYA) 1 else 0)
            }
            PrimaryTabRow(selectedTabIndex = tabIndex, containerColor = Color.Transparent) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("账号密码", style = MaterialTheme.typography.titleSmall, fontWeight = if (tabIndex == 0) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("验证码", style = MaterialTheme.typography.titleSmall, fontWeight = if (tabIndex == 1) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
                )
                Tab(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    text = { Text("扫码", style = MaterialTheme.typography.titleSmall, fontWeight = if (tabIndex == 2) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
                )
            }

            when (tabIndex) {
                0 -> PasswordLoginPane(platform = platform, state = state, viewModel = viewModel)
                1 -> SmsLoginPane(platform = platform, state = state, viewModel = viewModel)
                else -> QrLoginPane(platform = platform, state = state, viewModel = viewModel)
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LoggedInAccountCard(
    account: AccountState,
    isBusy: Boolean,
    onLogout: () -> Unit
) {
    SettingsCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccountAvatar(avatarUrl = account.avatarUrl, fallbackText = account.displayName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = listOfNotNull(
                            account.uid?.let { "UID $it" },
                            account.methodLabel
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    account.loggedInAt?.let { at ->
                        Text(
                            text = "登录时间 ${formatDateTime(at)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = "登录信息仅保存在本机，随应用专属存储隔离。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onLogout,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("退出登录") }
        }
    }
}

@Composable
private fun PasswordLoginPane(
    platform: AccountPlatform,
    state: AccountUiState,
    viewModel: AccountViewModel
) {
    var account by rememberSaveable(platform) { mutableStateOf("") }
    var password by rememberSaveable(platform) { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (platform == AccountPlatform.XIMALAYA) {
            SettingsMessageBanner(
                message = "喜马拉雅未开放网页账号密码登录接口，请使用「验证码」登录或「扫码」登录；也可在下方导入极速版 Cookie。",
                isError = false
            )
        } else if (platform == AccountPlatform.BILIBILI) {
            SettingsMessageBanner(
                message = "哔哩哔哩在风险环境下会要求滑块验证（极客验证），若提示验证码错误请改用「扫码」登录。",
                isError = false
            )
        }

        OutlinedTextField(
            value = account,
            onValueChange = { account = it },
            label = { Text(if (platform == AccountPlatform.BILIBILI) "账号（手机号 / 邮箱 / 用户名）" else "账号（手机号 / 邮箱）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { viewModel.loginWithPassword(platform, account, password) },
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("登录")
            }
        }

        // 喜马拉雅：网页未开放密码登录，提供极速版 Cookie 导入兜底
        if (platform == AccountPlatform.XIMALAYA) {
            CookieImportRow(platform = platform, state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun SmsLoginPane(
    platform: AccountPlatform,
    state: AccountUiState,
    viewModel: AccountViewModel
) {
    var phone by rememberSaveable(platform) { mutableStateOf("") }
    var code by rememberSaveable(platform) { mutableStateOf("") }
    var showCaptcha by remember(platform) { mutableStateOf(false) }
    val phoneValid = Regex("^\\+?[0-9]{6,18}$").matches(phone.trim())
    val latestPhone by rememberUpdatedState(phone)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (platform == AccountPlatform.XIMALAYA) {
            SettingsMessageBanner(
                message = "点击「获取验证码」后需完成官方安全验证（极验滑块），通过后向手机号发送短信验证码。",
                isError = false
            )
        } else {
            SettingsMessageBanner(
                message = "哔哩哔哩发送短信验证码前需要完成极客验证，若提示「验证码错误」请改用「扫码」登录。",
                isError = false
            )
        }

        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    if (platform == AccountPlatform.XIMALAYA) {
                        if (!phoneValid) {
                            viewModel.notifyCaptchaError("请填写正确的手机号（6–18 位数字，可含 + 区号）")
                        } else {
                            showCaptcha = true
                        }
                    } else {
                        viewModel.sendSmsCode(platform, phone)
                    }
                },
                enabled = !state.isBusy && state.smsCountdown == 0,
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Text(if (state.smsCountdown > 0) "${state.smsCountdown}s 后重发" else "获取验证码")
            }
        }
        Button(
            onClick = { viewModel.loginWithSms(platform, phone, code) },
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("登录")
            }
        }

        if (platform == AccountPlatform.XIMALAYA) {
            val smsHint = if (showCaptcha) "请在弹窗中完成滑块验证" else "验证码登录由喜马拉雅官方登录服务提供，凭据仅保存在本机"
            Text(
                text = smsHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showCaptcha) {
        GeetestCaptchaDialog(
            onDismiss = { showCaptcha = false },
            onSuccess = { captcha: SmsCaptcha ->
                showCaptcha = false
                viewModel.sendSmsCode(platform, latestPhone, captcha)
            }
        )
    }
}

@Composable
private fun QrLoginPane(
    platform: AccountPlatform,
    state: AccountUiState,
    viewModel: AccountViewModel
) {
    // 进入扫码页即申请二维码并每 2 秒轮询；离开时停止轮询
    LaunchedEffect(platform) {
        viewModel.startQrLogin(platform)
    }
    DisposableEffect(platform) {
        onDispose { viewModel.stopQrLogin() }
    }

    val ticket = state.qrTicket
    val status = state.qrStatus
    val qrContent = ticket?.content
    val qrImageBase64 = ticket?.imageBase64

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = Color.White,
                    modifier = Modifier.size(208.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when {
                            state.isQrLoading -> CircularProgressIndicator()
                            qrContent != null -> {
                                val bitmap = remember(qrContent) { generateQrBitmap(qrContent, 560) }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "登录二维码",
                                        modifier = Modifier.size(196.dp)
                                    )
                                } else {
                                    Text("二维码生成失败，请刷新", color = Color.Black)
                                }
                            }

                            qrImageBase64 != null -> {
                                val bitmap = remember(qrImageBase64) { decodeBase64Bitmap(qrImageBase64, 480) }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "登录二维码",
                                        modifier = Modifier.size(196.dp)
                                    )
                                } else {
                                    Text("二维码解析失败，请刷新", color = Color.Black)
                                }
                            }

                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = state.qrMessage ?: "二维码已失效",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    FilledTonalButton(onClick = { viewModel.startQrLogin(platform) }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("刷新二维码")
                                    }
                                }
                            }
                        }
                    }
                }

                val statusText = when {
                    state.isQrLoading -> "正在获取二维码…"
                    status == QrLoginStatus.WAITING -> "请使用${platform.label} App 扫一扫"
                    status == QrLoginStatus.SCANNED -> state.qrMessage ?: "已扫码，请在手机上确认登录"
                    status == QrLoginStatus.CONFIRMED -> "登录成功"
                    else -> state.qrMessage ?: "二维码已失效，点击上方按钮刷新"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (status == QrLoginStatus.EXPIRED || status == QrLoginStatus.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.Center
                )

                if (ticket != null && status != QrLoginStatus.EXPIRED && status != QrLoginStatus.ERROR) {
                    Text(
                        text = if (platform == AccountPlatform.XIMALAYA) "打开喜马拉雅 App → 右上角扫一扫，确认后自动登录"
                        else "打开哔哩哔哩 App → 扫一扫登录，确认后自动登录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    IconButton(onClick = { viewModel.startQrLogin(platform) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新二维码")
                    }
                }
            }
        }

        if (platform == AccountPlatform.XIMALAYA) {
            CookieImportRow(platform = platform, state = state, viewModel = viewModel)
        }
    }
}

/** 喜马拉雅极速版 Cookie 导入（扫码不可用时的兜底方式） */
@Composable
private fun CookieImportRow(
    platform: AccountPlatform,
    state: AccountUiState,
    viewModel: AccountViewModel
) {
    var showDialog by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = { showDialog = true }, enabled = !state.isBusy) {
            Text("导入喜马拉雅极速版 Cookie 登录")
        }
    }
    if (showDialog) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("导入喜马拉雅登录信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "在喜马拉雅极速版登录后，获取包含 1&_token=... 与 1&_device=... 的完整 Cookie 并粘贴到下方。信息仅保存在本机，不会上传服务器。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Cookie") },
                        maxLines = 6
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        viewModel.importCookie(platform, text)
                    },
                    enabled = text.isNotBlank()
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消") }
            }
        )
    }
}

internal fun formatDateTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

/** 供其它文件使用的系统版本判断（Android 12+ 才支持动态取色） */
internal val isDynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S