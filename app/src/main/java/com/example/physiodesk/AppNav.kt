package com.example.physiodesk

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

// Navigation graph: launch -> onboarding -> auth (mobile, OTP) -> setup -> main (tabs + detail screens).

object Routes {
    const val LAUNCH = "launch"
    const val ONBOARDING = "onboarding"
    const val AUTH = "auth"
    const val MOBILE = "mobile"
    const val OTP = "otp/{mobile}"
    const val SETUP = "setup"
    const val MAIN = "main"
    const val HOME = "home"
    const val PATIENTS = "patients"
    const val PAYMENTS = "payments"
    const val PROFILE = "profile"
    const val NEW_VISIT = "new_visit?patientId={patientId}"
    const val VISIT = "visit/{id}"
    const val PAY = "pay/{id}"
    const val PAY_PATIENT = "pay_patient/{id}"
    const val RESCHEDULE = "reschedule/{patientId}?visitId={visitId}"
    const val PATIENT = "patient/{id}"
    const val EDIT_PATIENT = "edit_patient/{id}"
    const val EDIT_PROFILE = "edit_profile"

    fun otp(mobile: String) = "otp/$mobile"
    fun newVisit(patientId: String? = null) = if (patientId == null) "new_visit" else "new_visit?patientId=$patientId"
    fun visit(id: String) = "visit/$id"
    fun pay(id: String) = "pay/$id"
    fun payPatient(id: String) = "pay_patient/$id"
    fun reschedule(patientId: String, visitId: String? = null) =
        if (visitId == null) "reschedule/$patientId" else "reschedule/$patientId?visitId=$visitId"
    fun patient(id: String) = "patient/$id"
    fun editPatient(id: String) = "edit_patient/$id"
}

private data class NavTab(val route: String, val label: Int, val icon: ImageVector)

private val navTabs = listOf(
    NavTab(Routes.HOME, R.string.nav_home, AppIcons.Home),
    NavTab(Routes.PATIENTS, R.string.nav_patients, AppIcons.Users),
    NavTab(Routes.PAYMENTS, R.string.nav_payments, AppIcons.Wallet),
    NavTab(Routes.PROFILE, R.string.nav_profile, AppIcons.User),
)

/** Clears the back stack and opens [route]. */
private fun NavHostController.reset(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val inMain = entry?.destination?.parent?.route == Routes.MAIN
    val showTabs = route in navTabs.map { it.route }
    val session by Supa.session.collectAsState()

    LaunchedEffect(Unit) {
        Snack.events.collect { e ->
            val result = snackbar.showSnackbar(
                message = e.message,
                actionLabel = e.action,
                duration = if (e.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) e.onAction?.invoke()
        }
    }

    // Signed out (by the user, account deletion, or an expired session): back to sign in.
    LaunchedEffect(session == null, inMain) {
        if (session == null && inMain) nav.reset(Routes.AUTH)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        NavHost(navController = nav, startDestination = Routes.LAUNCH, modifier = Modifier.fillMaxSize()) {
            composable(Routes.LAUNCH) {
                LaunchScreen(onDestination = { nav.reset(it) })
            }
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onDone = { nav.reset(Routes.AUTH) })
            }
            navigation(startDestination = Routes.MOBILE, route = Routes.AUTH) {
                composable(Routes.MOBILE) {
                    MobileNumberScreen(onOtpSent = { mobile -> nav.navigate(Routes.otp(mobile)) })
                }
                composable(Routes.OTP, arguments = listOf(navArgument("mobile") { type = NavType.StringType })) { e ->
                    OtpScreen(
                        mobile = e.arguments?.getString("mobile").orEmpty(),
                        onVerified = { needsSetup -> nav.reset(if (needsSetup) Routes.SETUP else Routes.MAIN) },
                        onEditNumber = { nav.popBackStack() },
                    )
                }
            }
            composable(Routes.SETUP) {
                ProfileFormScreen(isSetup = true, onDone = { nav.reset(Routes.MAIN) }, onBack = {})
            }
            navigation(startDestination = Routes.HOME, route = Routes.MAIN) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onNewVisit = { nav.navigate(Routes.newVisit()) },
                        onOpenVisit = { nav.navigate(Routes.visit(it)) },
                        onOpenPayments = { nav.openTab(Routes.PAYMENTS) },
                    )
                }
                composable(Routes.PATIENTS) {
                    PatientsScreen(
                        onOpenPatient = { nav.navigate(Routes.patient(it)) },
                        onNewVisit = { nav.navigate(Routes.newVisit()) },
                        onOpenPayments = { nav.openTab(Routes.PAYMENTS) },
                    )
                }
                composable(Routes.PAYMENTS) {
                    PaymentsScreen(
                        onCollect = { nav.navigate(Routes.pay(it)) },
                        onOpenVisit = { nav.navigate(Routes.visit(it)) },
                    )
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(onEditProfile = { nav.navigate(Routes.EDIT_PROFILE) })
                }
                composable(Routes.EDIT_PROFILE) {
                    ProfileFormScreen(isSetup = false, onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() })
                }
                composable(
                    Routes.NEW_VISIT,
                    arguments = listOf(navArgument("patientId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { e ->
                    NewVisitScreen(
                        presetPatientId = e.arguments?.getString("patientId"),
                        onClose = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                        onViewVisit = { nav.navigate(Routes.visit(it)) },
                    )
                }
                composable(Routes.VISIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    VisitDetailsScreen(
                        visitId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onCollect = { nav.navigate(Routes.pay(it)) },
                        onOpenPatient = { nav.navigate(Routes.patient(it)) },
                        onReschedule = { patientId, visitId -> nav.navigate(Routes.reschedule(patientId, visitId)) },
                    )
                }
                composable(
                    Routes.RESCHEDULE,
                    arguments = listOf(
                        navArgument("patientId") { type = NavType.StringType },
                        navArgument("visitId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { e ->
                    RescheduleScreen(
                        patientId = e.arguments?.getString("patientId").orEmpty(),
                        visitId = e.arguments?.getString("visitId"),
                        onBack = { nav.popBackStack() },
                        onDone = { nav.popBackStack() },
                    )
                }
                composable(Routes.PAY, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    CollectPaymentScreen(
                        visitId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onDone = { nav.popBackStack() },
                        onAddUpi = { nav.navigate(Routes.EDIT_PROFILE) },
                    )
                }
                composable(Routes.PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    PatientRecordScreen(
                        patientId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onOpenVisit = { nav.navigate(Routes.visit(it)) },
                        onNewVisit = { nav.navigate(Routes.newVisit(it)) },
                        onEdit = { nav.navigate(Routes.editPatient(it)) },
                        onCollect = { nav.navigate(Routes.pay(it)) },
                        onCollectAll = { nav.navigate(Routes.payPatient(it)) },
                        onReschedule = { nav.navigate(Routes.reschedule(it)) },
                    )
                }
                composable(Routes.PAY_PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    CollectPatientPaymentScreen(
                        patientId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onDone = { nav.popBackStack() },
                        onAddUpi = { nav.navigate(Routes.EDIT_PROFILE) },
                    )
                }
                composable(Routes.EDIT_PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    EditPatientScreen(patientId = e.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
                }
            }
        }

        if (showTabs) {
            FloatingNavBar(
                currentRoute = route,
                onTab = { if (route != it) nav.openTab(it) },
                onNewVisit = { nav.navigate(Routes.newVisit()) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = if (showTabs) 112.dp else 8.dp),
        )
    }
}

/** Floating white bar with 4 tabs and a raised round "+" button in the centre (Figma Make design). */
@Composable
private fun FloatingNavBar(currentRoute: String?, onTab: (String) -> Unit, onNewVisit: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val newVisitLabel = stringResource(R.string.action_new_visit)
    Box(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            shadowElevation = 10.dp,
            modifier = Modifier.padding(top = 26.dp).fillMaxWidth().height(68.dp),
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                navTabs.take(2).forEach { tab -> NavItem(tab, currentRoute == tab.route, { onTab(tab.route) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(64.dp))
                navTabs.drop(2).forEach { tab -> NavItem(tab, currentRoute == tab.route, { onTab(tab.route) }, Modifier.weight(1f)) }
            }
        }
        Box(
            modifier = Modifier
                .size(60.dp)
                .shadow(10.dp, CircleShape, ambientColor = scheme.primary, spotColor = scheme.primary)
                .border(4.dp, scheme.background, CircleShape)
                .clip(CircleShape)
                .background(scheme.primary)
                .clickable(role = Role.Button, onClick = onNewVisit)
                .semantics { contentDescription = newVisitLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Plus, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun NavItem(tab: NavTab, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (selected) MaterialTheme.colorScheme.primary else designColors().navInactive
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(3.dp))
        Text(stringResource(tab.label), color = color, fontSize = 11.sp, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}