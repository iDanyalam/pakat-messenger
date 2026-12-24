@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pakat.messenger.data.RefreshBus
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
fun AppRoot(
    vm: MainViewModel = viewModel(),
    pendingThreadKey: String? = null,
    onPendingThreadHandled: () -> Unit = {},
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val ctx = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val versionName = remember { appVersionName(ctx) }

    val conversations by vm.conversations.collectAsState()
    val quarantine by vm.quarantine.collectAsState()
    val unreadTotal by vm.unreadTotal.collectAsState()

    val topRoutes = setOf("conversations", "contacts")
    val showBottomBar = route == null || route in topRoutes

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    LaunchedEffect(Unit) {
        val missing = missingPermissions(ctx)
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
    }

    // به‌روزرسانی فوری فهرست پیام‌ها با هر سیگنال (شروع مجدد برنامه، پیامک جدید، ...)
    val busTick by RefreshBus.tick.collectAsState()
    LaunchedEffect(busTick) { vm.refresh() }

    // لمس اعلان ← باز شدن مستقیم همان گفتگو
    LaunchedEffect(pendingThreadKey) {
        val key = pendingThreadKey
        if (!key.isNullOrBlank()) {
            nav.navigate("thread/" + Uri.encode(key)) { launchSingleTop = true }
            onPendingThreadHandled()
        }
    }

    var confirmResetFilters by remember { mutableStateOf(false) }
    var confirmResetApp by remember { mutableStateOf(false) }

    // ----- منوی کناری -----
    // ریشه‌ی باگ «صفحه‌ی خالی با لمس منو»: باز/بسته‌شدن منو و جابه‌جایی صفحه هم‌زمان و بی‌هماهنگی اجرا می‌شدند.
    //  • هر لمس دکمه‌ی منو یک drawerState.open() جدید راه می‌انداخت؛ لمس دوباره یا لمسی وسط انیمیشن
    //    انیمیشن قبلی را لغو می‌کرد و منو بین «باز» و «بسته» گیر می‌کرد (پرده‌ی تیره روی صفحه، بدون منو).
    //  • انتخاب گزینه‌ی منو هم‌زمان close() و navigate() را صدا می‌زد؛ صفحه‌ی جدید غیر اصلی است و
    //    gesturesEnabled=false می‌شود، پس پرده‌ی منو دیگر با لمس بسته نمی‌شد و فقط Back صفحه را پاک می‌کرد.
    //  • منو BackHandler نداشت؛ Back به‌جای بستن منو، صفحه یا خود برنامه را می‌بست.
    // راه‌حل: یک کار (Job) واحد برای منو، نادیده گرفتن لمس تکراری، رفتن به صفحه‌ی جدید فقط پس از بسته‌شدن کامل منو،
    // بستن قطعی منو با هر تغییر صفحه، فعال ماندن لمس پرده تا وقتی منو باز است، و بستن منو با Back.
    val drawerOps = remember { DrawerOps() }

    fun openDrawer() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - drawerOps.lastOpenAt < 400 || drawerOps.job?.isActive == true || drawerState.isOpen) return
        drawerOps.lastOpenAt = now
        drawerOps.job = scope.launch { runCatching { drawerState.open() } }
    }

    fun closeDrawer(then: (() -> Unit)? = null) {
        // لمس دوباره‌ی گزینه یا Back وسط بسته‌شدن نادیده گرفته می‌شود تا دو بار جابه‌جا نشویم
        if (drawerOps.closing) return
        drawerOps.job?.cancel()
        drawerOps.closing = true
        drawerOps.job = scope.launch {
            try {
                try {
                    drawerState.close()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // انیمیشن با کشیدن انگشت قطع شد؛ اگر خود این کار لغو نشده، ادامه بده
                    ensureActive()
                }
                then?.invoke()
            } finally {
                drawerOps.closing = false
            }
        }
    }

    // تغییر صفحه به هر صفحه‌ی غیر اصلی (مثلاً لمس یک گفتگو پشت پرده وسط باز شدن منو) منو را کامل می‌بندد
    // تا منو یا پرده‌ی نیمه‌باز روی صفحه‌ی جدید نماند.
    LaunchedEffect(route) {
        val notClosed = drawerState.currentValue != DrawerValue.Closed || drawerState.targetValue != DrawerValue.Closed
        if (route !in topRoutes && notClosed && !drawerOps.closing) {
            drawerOps.job?.cancel()
            drawerState.snapTo(DrawerValue.Closed)
        }
    }

    val drawerVisible = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open

    // نتیجه‌ی کارهای گروهی (حتی اگر کاربر صفحه را ترک کرده باشد)
    BulkOutcomeToasts()

    // ظاهر شیشه‌ای: محتوای پشت منوی کناری فقط تا وقتی منو باز است تار می‌شود (RenderEffect)
    val glass = glassActive()
    val glassBlur = androidx.compose.ui.platform.LocalDensity.current.run { 18.dp.toPx() }
    val canBlur = LocalGlassBlur.current
    val drawerBlur by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (glass && canBlur && drawerVisible) 1f else 0f,
        label = "drawerBlur",
    )
    val contentModifier = if (glass && canBlur) {
        Modifier.graphicsLayer {
            val f = drawerBlur
            renderEffect = if (f > 0.02f) androidx.compose.ui.graphics.BlurEffect(glassBlur * f, glassBlur * f, androidx.compose.ui.graphics.TileMode.Clamp) else null
        }
    } else Modifier

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = if (glass) androidx.compose.ui.graphics.Color.Black.copy(alpha = if (canBlur) 0.18f else 0.32f) else androidx.compose.material3.DrawerDefaults.scrimColor,
        // تا وقتی منو باز است لمس پرده و کشیدن برای بستن همیشه فعال است
        gesturesEnabled = showBottomBar || drawerVisible,
        drawerContent = {
            // Back وقتی منو باز است فقط منو را می‌بندد. داخل drawerContent ثبت می‌شود (بعد از NavHost)
            // تا اولویتش از Back خود NavHost بالاتر باشد.
            androidx.activity.compose.BackHandler(enabled = drawerVisible) { closeDrawer() }
            ModalDrawerSheet(
                drawerContainerColor = if (glass) {
                    MaterialTheme.colorScheme.surface.copy(alpha = if (canBlur) 0.72f else 0.92f)
                } else MaterialTheme.colorScheme.surface,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
                modifier = if (glass) Modifier.glassEdge(androidx.compose.material3.DrawerDefaults.shape) else Modifier,
            ) {
                DrawerContent(
                    currentRoute = route,
                    versionName = versionName,
                    quarantineCount = quarantine.size,
                    onNavigate = { target ->
                        // اول منو کامل بسته می‌شود، بعد صفحه عوض می‌شود (نه هم‌زمان)
                        closeDrawer {
                            when {
                                target == route -> Unit
                                target in topRoutes -> goTab(nav, target)
                                else -> nav.navigate(target) { launchSingleTop = true }
                            }
                        }
                    },
                    onResetFilters = {
                        closeDrawer()
                        confirmResetFilters = true
                    },
                    onResetApp = {
                        closeDrawer()
                        confirmResetApp = true
                    },
                )
            }
        },
    ) {
        // ریشه‌ی «نوار سیاه پایین صفحه»: قرص ناوبری قبلاً در bottomBar همین Scaffold بود. Scaffold برای
        // bottomBar یک ردیف تمام‌عرض (ارتفاع قرص + نوار ناوبری سیستم) رزرو می‌کرد و NavHost را بالای آن
        // تمام می‌کرد؛ آن ردیف خالی رنگ containerColor (پس‌زمینه‌ی سیاه تم تیره) را نشان می‌داد و فهرست
        // هرگز زیر قرص نمی‌رفت. حالا bottomBar نداریم: قرص و دکمه‌ی پیام جدید شناورند و خود صفحه
        // (Screen) آن‌ها را روی محتوای تمام‌صفحه می‌کشد؛ نوار ناوبری سیستم شفاف است و فقط padding می‌گیرد.
        val pillNav: @Composable (Modifier) -> Unit = { m ->
            BottomPillNav(m, selectedRoute = route, unread = unreadTotal, onSelect = { goTab(nav, it) })
        }
        val bottomNav: (@Composable (Modifier) -> Unit)? = if (showBottomBar) pillNav else null
        androidx.compose.runtime.CompositionLocalProvider(LocalBottomNav provides bottomNav) {
        Scaffold(
            modifier = contentModifier,
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { pad ->
            NavHost(nav, startDestination = "conversations", modifier = Modifier.padding(pad).consumeWindowInsets(pad)) {
                composable("conversations") {
                    MessagesScreen(
                        vm = vm,
                        onOpen = { nav.navigate("thread/" + Uri.encode(it)) },
                        onOpenFilters = { nav.navigate("filters") },
                        onOpenDrawer = { openDrawer() },
                    )
                }
                composable("contacts") {
                    ContactsScreen(vm = vm, onOpen = { nav.navigate("thread/" + Uri.encode(it)) }, onOpenDrawer = { openDrawer() })
                }
                composable("thread/{key}") { e ->
                    val k = Uri.decode(e.arguments?.getString("key") ?: "")
                    ThreadScreen(
                        key = k,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenProfile = { nav.navigate("profile/" + Uri.encode(k)) { launchSingleTop = true } },
                    )
                }
                composable("profile/{key}") { e ->
                    val k = Uri.decode(e.arguments?.getString("key") ?: "")
                    ProfileScreen(
                        key = k,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenThread = { nav.popBackStack() },
                    )
                }
                composable("filters") {
                    RulesScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate("rule/" + Uri.encode(it)) },
                        onNew = { nav.navigate("rule/new") },
                        onSim = { nav.navigate("simulator") },
                    )
                }
                composable("rule/{id}") { e ->
                    RuleEditorScreen(vm, Uri.decode(e.arguments?.getString("id") ?: "new"), onDone = { nav.popBackStack() })
                }
                composable("simulator") { SimulatorScreen(onBack = { nav.popBackStack() }) }
                composable("quarantine") { QuarantineScreen(vm, onBack = { nav.popBackStack() }) }
                composable("settings") {
                    SettingsScreen(vm, onBack = { nav.popBackStack() }, onSim = { nav.navigate("simulator") })
                }
                composable("lists") { ListsScreen(vm, onBack = { nav.popBackStack() }) }
                composable("dashboard") { DashboardScreen(vm, onBack = { nav.popBackStack() }) }
            }
        }
        }
    }

    if (confirmResetFilters) {
        AlertDialog(
            onDismissRequest = { confirmResetFilters = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("ریست فیلترها؟") },
            text = { Text("همه‌ی فیلترها و فهرست‌ها (سفید، سیاه، کلمات تبلیغاتی، گروه‌ها و گروه‌بندی گفتگوها) به حالت پیش‌فرض برمی‌گردند. پیام‌ها و قرنطینه دست نمی‌خورند.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetFilters = false
                    vm.resetFilters { toast(ctx, "فیلترها ریست شد") }
                }) { Text("ریست فیلترها") }
            },
            dismissButton = { TextButton(onClick = { confirmResetFilters = false }) { Text("انصراف") } },
        )
    }
    if (confirmResetApp) {
        AlertDialog(
            onDismissRequest = { confirmResetApp = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("ریست کامل برنامه؟") },
            text = { Text("همه‌ی فیلترها، فهرست‌ها، پیام‌های قرنطینه/هرزنامه/سطل حذف، گزارش‌ها و تنظیمات ظاهری (فونت، اندازه و حالت نمایش) پاک و برنامه به حالت اولیه برمی‌گردد.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetApp = false
                    vm.resetApp {
                        toast(ctx, "برنامه به حالت اولیه بازگشت")
                        nav.navigate("conversations") {
                            popUpTo("conversations") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }) { Text("ریست برنامه") }
            },
            dismissButton = { TextButton(onClick = { confirmResetApp = false }) { Text("انصراف") } },
        )
    }
}

/** وضعیت غیرقابل‌مشاهده‌ی منوی کناری: کار در حال اجرا و زمان آخرین لمس (بدون recomposition). */
private class DrawerOps {
    var job: kotlinx.coroutines.Job? = null
    var lastOpenAt: Long = 0L
    var closing: Boolean = false
}

private fun goTab(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo("conversations") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun DrawerContent(
    currentRoute: String?,
    versionName: String,
    quarantineCount: Int,
    onNavigate: (String) -> Unit,
    onResetFilters: () -> Unit,
    onResetApp: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
    ) {
        // سربرگ منوی کناری
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // آیکن اصلی برنامه در سربرگ منوی کناری
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.pakat.messenger.R.drawable.ic_launcher_image),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("پاکت", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                Text("نسخه $versionName", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(8.dp))

        Column(Modifier.padding(horizontal = 12.dp)) {
            DrawerItem("گفتگوها", ChatIcon, selected = currentRoute == "conversations") { onNavigate("conversations") }
            DrawerItem("مخاطبین", Icons.Default.Person, selected = currentRoute == "contacts") { onNavigate("contacts") }
            DrawerItem("داشبورد و گزارش", Icons.AutoMirrored.Filled.List, selected = currentRoute == "dashboard") { onNavigate("dashboard") }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            DrawerSectionLabel("مدیریت")

            DrawerItem(
                label = "تنظیمات برنامه",
                icon = Icons.Default.Settings,
                subtitle = "ظاهر، خروجی/ورودی و درباره‌ی برنامه",
                selected = currentRoute == "settings",
            ) { onNavigate("settings") }
            DrawerItem(
                label = "فیلترها",
                icon = FilterListIcon,
                subtitle = "قوانین فیلتر و دسته‌بندی پیام‌ها",
                selected = currentRoute == "filters",
            ) { onNavigate("filters") }
            DrawerItem(
                label = "فهرست‌ها",
                icon = Icons.AutoMirrored.Filled.List,
                subtitle = "فهرست سفید و سیاه، کلمات تبلیغاتی، گروه‌ها",
                selected = currentRoute == "lists",
            ) { onNavigate("lists") }
            DrawerItem(
                label = "قرنطینه",
                icon = Icons.Default.Warning,
                subtitle = "پیام‌های قرنطینه، هرزنامه و سطل حذف",
                badge = quarantineCount,
                selected = currentRoute == "quarantine",
            ) { onNavigate("quarantine") }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            DrawerSectionLabel("بازنشانی")

            DrawerItem(
                label = "ریست فیلترها",
                icon = Icons.Default.Refresh,
                subtitle = "بازگشت فیلترها و فهرست‌ها به پیش‌فرض",
                onClick = onResetFilters,
            )
            DrawerItem(
                label = "ریست برنامه",
                icon = Icons.Default.Delete,
                subtitle = "پاک‌کردن همه‌ی داده‌ها و تنظیمات",
                onClick = onResetApp,
            )

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
        }

        // اطلاعات توسعه‌دهنده و نسخه‌ی برنامه
        Column(Modifier.padding(horizontal = 28.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("اطلاعات توسعه‌دهنده", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(6.dp))
            Text("توسعه‌دهنده: تیم پاکت", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("نسخه‌ی برنامه: $versionName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "پردازش کاملاً آفلاین روی همین دستگاه انجام می‌شود؛ بدون اینترنت و بدون ارسال پیام‌ها.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    subtitle: String? = null,
    badge: Int = 0,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (badge > 0) {
            Box(
                Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).clip(PillShape).background(AccentOrange).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (badge > 99) "99+" else badge.toString(), style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * قرص ناوبری شناور (گفتگوها / مخاطبین): جمع‌وجور، هم‌قد دکمه‌ی پیام جدید، شیشه‌ای در ظاهر شیشه‌ای.
 * جای آن (گوشه‌ی پایین-راست) را [Screen] تعیین می‌کند.
 */
@Composable
private fun BottomPillNav(modifier: Modifier, selectedRoute: String?, unread: Int, onSelect: (String) -> Unit) {
    Row(
        modifier
            .height(FloatingControlHeight)
            .floatingSurface(PillShape)
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PillNavItem("گفتگوها", ChatIcon, selected = selectedRoute == null || selectedRoute == "conversations", badge = unread) { onSelect("conversations") }
        PillNavItem("مخاطبین", Icons.Default.Person, selected = selectedRoute == "contacts") { onSelect("contacts") }
    }
}

@Composable
private fun PillNavItem(label: String, icon: ImageVector, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val selBg = if (glassActive()) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        Modifier
            .fillMaxHeight()
            .clip(PillShape)
            .background(if (selected) selBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (badge > 0) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).clip(PillShape).background(AccentOrange).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (badge > 99) "99+" else badge.toString(), style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}
