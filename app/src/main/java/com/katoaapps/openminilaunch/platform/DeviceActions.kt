package com.katoaapps.openminilaunch.platform

import com.katoaapps.openminilaunch.R
import com.katoaapps.openminilaunch.features.calendar.model.CalendarDraft
import com.katoaapps.openminilaunch.features.bubbles.AppBubbleLaunchResult
import com.katoaapps.openminilaunch.features.bubbles.AppBubbleManager
import com.katoaapps.openminilaunch.features.ai.AiHandoffMode
import com.katoaapps.openminilaunch.features.ai.AiHandoffResult
import com.katoaapps.openminilaunch.features.ai.AiProviderCatalog
import com.katoaapps.openminilaunch.features.ai.AiProviderOption
import com.katoaapps.openminilaunch.features.apps.LauncherAppRepository
import com.katoaapps.openminilaunch.features.apps.LauncherPackageRemoval
import com.katoaapps.openminilaunch.features.apps.LauncherShortcutRepository
import com.katoaapps.openminilaunch.features.apps.LegacyLauncherShortcutRepository
import com.katoaapps.openminilaunch.features.privatespace.PrivateSpaceRepository
import com.katoaapps.openminilaunch.features.workprofile.WorkProfileRepository
import com.katoaapps.openminilaunch.features.workprofile.WorkProfileSnapshot
import com.katoaapps.openminilaunch.features.conversations.ConversationNotificationStore
import com.katoaapps.openminilaunch.features.contacts.CallingAppOption
import com.katoaapps.openminilaunch.features.magic.normalizedWebUrl
import com.katoaapps.openminilaunch.features.messaging.MessagingDeviceActions
import com.katoaapps.openminilaunch.features.messaging.MessagingProviderOption
import com.katoaapps.openminilaunch.features.messaging.MessagingProviderAvailability
import com.katoaapps.openminilaunch.features.messaging.ConversationShortcutDraftResult
import com.katoaapps.openminilaunch.features.messaging.PreferredMessageDraftResult
import com.katoaapps.openminilaunch.features.updates.GITHUB_LATEST_APK_URL
import com.katoaapps.openminilaunch.features.updates.GITHUB_RELEASES_URL
import com.katoaapps.openminilaunch.features.updates.PRIVACY_POLICY_URL
import com.katoaapps.openminilaunch.model.*
import com.katoaapps.openminilaunch.ui.apps.AllAppsActivity
import com.katoaapps.openminilaunch.ui.apps.PrivateAppsActivity
import com.katoaapps.openminilaunch.ui.apps.work.WorkAppsActivity

import android.Manifest
import android.app.ActivityOptions
import android.provider.AlarmClock
import android.content.Context
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.graphics.drawable.Drawable
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.app.SearchManager
import android.provider.Settings
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharedFlow

class DeviceActions(private val context: Context) {
    private val permissionSettings = PermissionSettingsNavigator(context)
    private val appBubbleManager = AppBubbleManager.get(context)
    private val launcherAppRepository = LauncherAppRepository.get(context)
    private val launcherShortcutRepository = LauncherShortcutRepository.get(context)
    private val legacyShortcutRepository = LegacyLauncherShortcutRepository.get(context)
    private val privateSpaceRepository = PrivateSpaceRepository.get(context)
    private val workProfileRepository = WorkProfileRepository.get(context)
    val launcherAppsRevision: StateFlow<Long> = launcherAppRepository.revision
    val launcherShortcutsRevision: StateFlow<Long> = launcherShortcutRepository.revision
    internal val launcherPackageRemovals: SharedFlow<LauncherPackageRemoval> =
        launcherAppRepository.packageRemovals
    private val labelCache = mutableMapOf<String, String>()
    private val contactSearch = ContactSearch(context)
    private val shareTargetDiscovery = ShareTargetDiscovery(context)
    private val directSmsSender = DirectSmsSender(context, ::isAssistantRoleHeld)
    private val legacyLockAdminComponent = ComponentName(
        context.packageName,
        "${context.packageName}.LockDeviceAdminReceiver",
    )
    private val messagingActions by lazy {
        MessagingDeviceActions(
            context = context,
            appLabel = ::appLabel,
            startActivity = ::start,
        )
    }

    fun isLockServiceEnabled(): Boolean {
        val component = ComponentName(context, LockScreenAccessibilityService::class.java)
        return context.getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { service ->
                val info = service.resolveInfo.serviceInfo
                ComponentName(info.packageName, info.name) == component
            } == true
    }

    fun supportsLockScreenAction(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    fun isHomeRoleHeld(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    } else {
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .resolveActivity(context.packageManager)
            ?.packageName == context.packageName
    }

    fun openHomeSettings(): Boolean = start(Intent(Settings.ACTION_HOME_SETTINGS))

    fun lockDevice(): Boolean = isLockServiceEnabled() && LockScreenAccessibilityService.lockScreen()

    fun lockAccessibilitySettingsIntent(): Intent {
        val service = ComponentName(context, LockScreenAccessibilityService::class.java)
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            // Android Settings uses this preference key to scroll to and highlight a row.
            // The protected details action is unavailable to ordinary third-party apps.
            .putExtra(EXTRA_SETTINGS_FRAGMENT_ARG_KEY, service.flattenToString())
    }

    fun openLockAccessibilitySettings() = start(lockAccessibilitySettingsIntent())

    fun isAssistantRoleAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.getSystemService(RoleManager::class.java)?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true

    fun isAssistantRoleHeld(): Boolean {
        val configuredAssistant = Settings.Secure.getString(
            context.contentResolver,
            "assistant",
        )?.let(ComponentName::unflattenFromString)
        if (configuredAssistant?.packageName == context.packageName) return true

        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }

    fun assistantRoleSelectionIntent(): Intent =
        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).takeIf(::canResolve)
            ?: Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)

    /** Removes the retired force-lock admin so future locks do not require a PIN. */
    fun removeLegacyLockAdmin() {
        val manager = context.getSystemService(DevicePolicyManager::class.java) ?: return
        if (manager.isAdminActive(legacyLockAdminComponent)) manager.removeActiveAdmin(legacyLockAdminComponent)
    }

    fun installedApps(): List<LauncherAppTarget> = launcherAppRepository.targets()

    fun installedShortcuts(): List<LauncherShortcutTarget> = launcherShortcutRepository.targets()

    fun recentConversationShortcuts(
        sendAutomatically: Boolean,
        preferredMessagingPackage: String?,
    ): List<LauncherShortcutTarget> = launcherShortcutRepository.recentConversationTargets(
        messagingActions.recentConversationPackages(
            sendAutomatically = sendAutomatically,
            preferredPackage = preferredMessagingPackage,
        ),
    )

    fun canAddressConversationDraft(packageName: String): Boolean =
        messagingActions.canAddressConversationDraft(packageName)

    fun canDraftToConversationShortcut(shortcut: LauncherShortcutTarget): Boolean =
        !shortcut.isWorkProfile &&
            shortcut.isAvailable &&
            messagingActions.canDraftToConversationShortcut(
                packageName = shortcut.packageName,
                shortcutId = shortcut.shortcutId,
                shortcutCategories = launcherShortcutRepository.categories(shortcut),
            )

    /**
     * Tries the provider's Direct Share draft contract first and preserves the existing shortcut
     * launch as a safe fallback when the installed provider version no longer accepts it.
     */
    internal fun openConversationShortcutDraft(
        shortcut: LauncherShortcutTarget,
        body: String,
    ): ConversationShortcutDraftResult {
        val draftOpened = !shortcut.isWorkProfile && messagingActions.openConversationShortcutDraft(
            packageName = shortcut.packageName,
            shortcutId = shortcut.shortcutId,
            shortcutCategories = launcherShortcutRepository.categories(shortcut),
            body = body,
        )
        return when {
            draftOpened -> ConversationShortcutDraftResult.DRAFT_OPENED
            launcherShortcutRepository.launch(shortcut) ->
                ConversationShortcutDraftResult.CONVERSATION_OPENED
            else -> ConversationShortcutDraftResult.FAILED
        }
    }

    fun syncPinnedLauncherShortcuts(selectionKeys: Collection<String>) {
        // A picker can change a saved target while the launcher shortcut query is cached.
        // Clear that snapshot first so Home resolves the new drawer or tile target immediately.
        launcherShortcutRepository.invalidate()
        launcherShortcutRepository.syncPinnedSelections(selectionKeys)
        legacyShortcutRepository.retainSelections(selectionKeys)
    }

    /** Gives an app a name inside OpenMindy; a blank name restores the system one. */
    fun renameLauncherApp(selectionKey: String, name: String?) {
        com.katoaapps.openminilaunch.features.apps.AppCustomLabels.ensureLoaded(context)
        if (com.katoaapps.openminilaunch.features.apps.AppCustomLabels.set(selectionKey, name)) {
            launcherAppRepository.invalidate()
        }
    }

    fun invalidateInstalledApps() {
        launcherAppRepository.invalidate()
        launcherShortcutRepository.invalidate()
    }

    internal fun isLauncherPackageInstalled(removal: LauncherPackageRemoval): Boolean =
        launcherAppRepository.isPackageInstalled(removal.packageName, removal.userSerial)

    fun refreshDynamicLauncherIcons() {
        launcherAppRepository.refreshDynamicIconsIfDateChanged()
    }

    fun resolveLauncherTarget(selectionKey: String): LauncherAppTarget =
        launcherAppRepository.resolve(selectionKey)

    fun resolveLauncherSelection(selectionKey: String): LauncherTarget =
        launcherShortcutRepository.resolve(selectionKey)
            ?: legacyShortcutRepository.resolve(selectionKey)
            ?: launcherAppRepository.resolve(selectionKey)

    fun normalizedLauncherSelectionKey(selectionKey: String): String? =
        launcherAppRepository.normalizedSelectionKey(selectionKey)

    fun launcherTargetLabel(selectionKey: String): String = resolveLauncherSelection(selectionKey).label

    fun launcherAppIcon(selectionKey: String): Drawable? =
        launcherAppRepository.icon(resolveLauncherTarget(selectionKey))

    fun launcherAppIcon(target: LauncherAppTarget): Drawable? = launcherAppRepository.icon(target)

    fun launcherTargetIcon(target: LauncherTarget): Drawable? = when (target) {
        is LauncherAppTarget -> launcherAppRepository.icon(target)
        is LauncherShortcutTarget -> launcherShortcutRepository.icon(target)
        is LegacyLauncherShortcutTarget -> legacyShortcutRepository.icon(target)
    }

    fun launchLauncherTarget(target: LauncherTarget, searchQuery: String? = null): Boolean {
        val launched = when (target) {
            is LauncherAppTarget -> launcherAppRepository.launch(target)
            is LauncherShortcutTarget -> launcherShortcutRepository.launch(target)
            is LegacyLauncherShortcutTarget -> legacyShortcutRepository.launch(target)
        }
        if (launched) {
            com.katoaapps.openminilaunch.features.apps.AppUsageRanking.ensureLoaded(context)
            com.katoaapps.openminilaunch.features.apps.AppUsageRanking.recordLaunch(target.selectionKey, searchQuery)
        }
        return launched
    }

    fun launchLauncherSelection(selectionKey: String): Boolean =
        launchLauncherTarget(resolveLauncherSelection(selectionKey))

    fun supportsAppBubbles(): Boolean = appBubbleManager.isSupported()

    fun appBubbleNotificationsGranted(): Boolean = appBubbleManager.notificationsGranted()

    fun appBubblesAllowed(): Boolean = appBubbleManager.bubblesAllowed()

    internal fun launchAppBubble(target: LauncherAppTarget): AppBubbleLaunchResult =
        appBubbleManager.launch(target)

    internal fun dismissAppBubble(target: LauncherAppTarget) =
        appBubbleManager.dismiss(target)

    fun appNotificationSettingsIntent(): Intent = appBubbleManager.notificationSettingsIntent()

    fun appBubbleSettingsIntent(): Intent = appBubbleManager.bubbleSettingsIntent()

    fun openAppNotificationSettings(): Boolean = start(appNotificationSettingsIntent())

    fun openAppBubbleSettings(): Boolean = start(appBubbleSettingsIntent())

    fun openLauncherTargetAppInfo(target: LauncherTarget): Boolean {
        if (launcherAppRepository.openAppDetails(target)) return true
        if (target.isWorkProfile) return false
        return start(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${target.packageName}"),
            ),
        )
    }

    fun openInstalledAppsSettings() = start(Intent(Settings.ACTION_APPLICATION_SETTINGS))

    fun openSystemSettings() = start(Intent(Settings.ACTION_SETTINGS))

    fun openAllApps() = start(Intent(context, AllAppsActivity::class.java))

    fun openPrivateApps() = start(Intent(context, PrivateAppsActivity::class.java))

    fun openWorkApps() = start(Intent(context, WorkAppsActivity::class.java))

    internal fun workProfileSnapshot(): WorkProfileSnapshot = workProfileRepository.snapshot()

    fun workProfileAvailable(): Boolean = workProfileRepository.snapshot().available

    fun setWorkProfilePaused(paused: Boolean): Boolean =
        workProfileRepository.setPaused(paused)

    fun privateContainerEntryPointAvailable(userGatewaySelectionKey: String?): Boolean =
        privateSpaceRepository.isEntryPointAvailable() ||
            userGatewaySelectionKey
                ?.let(::resolveLauncherSelection)
                ?.isAvailable == true

    fun openAllAppsFromBottom() = startWithAnimation(
        intent = Intent(context, AllAppsActivity::class.java),
        options = ActivityOptions.makeCustomAnimation(
            context,
            R.anim.slide_in_from_bottom,
            R.anim.hold_position,
        ),
    )

    fun appLabel(packageName: String): String {
        com.katoaapps.openminilaunch.features.apps.AppCustomLabels.ensureLoaded(context)
        com.katoaapps.openminilaunch.features.apps.AppCustomLabels.labelForPackage(packageName)?.let { return it }
        synchronized(labelCache) { labelCache[packageName]?.let { return it } }
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(context.getString(R.string.not_installed)).also { synchronized(labelCache) { labelCache[packageName] = it } }
    }

    /** Cheap installed check that avoids decoding the icon drawable just to test for it. */
    fun isAppInstalled(packageName: String): Boolean = runCatching {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    }.getOrDefault(false)

    fun appIcon(packageName: String): Drawable? {
        return runCatching { context.packageManager.getApplicationIcon(packageName) }
            .getOrNull()
    }

    fun launchPackage(packageName: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(packageName)?.let(::start) ?: false

    /** Opens the exact chat behind a conversation notification through its published shortcut. */
    fun openConversationShortcut(packageName: String, shortcutId: String): Boolean = runCatching {
        val launcherApps = context.getSystemService(android.content.pm.LauncherApps::class.java)
            ?: return false
        if (!launcherApps.hasShortcutHostPermission()) return false
        launcherApps.startShortcut(packageName, shortcutId, null, null, android.os.Process.myUserHandle())
        true
    }.getOrDefault(false)

    fun openClock(): Boolean {
        if (Build.MANUFACTURER.equals("samsung", ignoreCase = true) && launchPackage(SAMSUNG_CLOCK_PACKAGE)) {
            return true
        }
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        if (canResolve(showAlarms) && start(showAlarms)) return true
        CLOCK_PACKAGES.forEach { packageName ->
            if (launchPackage(packageName)) return true
        }
        val discoveredClock = installedApps().firstOrNull { app ->
            app.packageName.contains("clock", ignoreCase = true) ||
                app.label.equals("Clock", ignoreCase = true)
        }
        return discoveredClock?.let(::launchLauncherTarget) == true
    }

    fun launchAppGridSlot(slot: AppGridSlot, assignedTarget: String?, openDrawer: () -> Unit) {
        if (!assignedTarget.isNullOrBlank() && slot != AppGridSlot.DRAWER) {
            launchLauncherSelection(assignedTarget)
            return
        }
        when (slot) {
            AppGridSlot.NOTE -> createNote("")
            AppGridSlot.EVENT -> start(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI))
            AppGridSlot.WEATHER -> start(Intent(Intent.ACTION_VIEW, Uri.parse("https://weather.com/")))
            AppGridSlot.EXTRA -> openDrawer()
            AppGridSlot.CALL -> start(Intent(Intent.ACTION_DIAL))
            AppGridSlot.MESSAGE -> launchDefaultMessagesApp()
            AppGridSlot.FILES -> openFilesApp()
            AppGridSlot.DRAWER -> openDrawer()
        }
    }

    fun appGridSlotTargetPackage(slot: AppGridSlot, assignedTarget: String?): String? {
        if (!assignedTarget.isNullOrBlank() && slot != AppGridSlot.DRAWER) {
            return resolveLauncherSelection(assignedTarget).takeUnless(LauncherTarget::isWorkProfile)?.packageName
        }
        return if (slot == AppGridSlot.MESSAGE) Telephony.Sms.getDefaultSmsPackage(context) else null
    }

    fun searchContacts(query: String, useDemoData: Boolean = false): List<ContactResult> {
        return contactSearch.search(query, useDemoData)
    }

    private fun launchDefaultMessagesApp() {
        val packageName = Telephony.Sms.getDefaultSmsPackage(context)
        if (!packageName.isNullOrBlank()) launchPackage(packageName)
        else start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))
    }

    internal fun messagingProviderOptions(): List<MessagingProviderOption> =
        messagingActions.providerOptions()

    fun defaultMessagingAppLabel(): String = messagingActions.defaultMessagingAppLabel()

    internal fun messagingProviderAvailability(packageName: String): MessagingProviderAvailability =
        messagingActions.providerAvailability(packageName)

    internal fun openMessagingProviderInstallPage(packageName: String): Boolean =
        messagingActions.openProviderInstallPage(packageName)

    fun defaultMessagingPackage(): String? = messagingActions.defaultMessagingPackage()

    internal fun openPreferredMessageDraft(
        recipient: CommunicationRecipient,
        body: String,
        preferredPackage: String?,
    ): PreferredMessageDraftResult = messagingActions.openPreferredMessageDraft(
        recipient = recipient,
        body = body,
        preferredPackage = preferredPackage,
    )

    fun chooseMessagingApp(body: String): Boolean = messagingActions.chooseMessagingApp(body)

    internal fun sendSmsDirect(phone: String, body: String): DirectSmsResult {
        return directSmsSender.send(phone, body)
    }

    @Suppress("DEPRECATION")
    fun placeCall(phone: String, packageName: String? = null): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ||
            runCatching { PhoneNumberUtils.isEmergencyNumber(phone) }.getOrDefault(false)
        ) {
            return dial(phone, packageName)
        }
        val direct = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(phone)}"))
        if (!packageName.isNullOrBlank() && start(Intent(direct).setPackage(packageName))) {
            return true
        }
        return if (packageName == null && canResolve(direct) && start(direct)) {
            true
        } else {
            dial(phone, packageName)
        }
    }

    /** Applies the launcher-wide behavior while preserving an explicit calling-app route. */
    fun openCall(
        phone: String,
        packageName: String? = null,
        automatically: Boolean,
    ): Boolean = if (automatically) {
        placeCall(phone, packageName)
    } else {
        dial(phone, packageName)
    }

    /** Opens a dial request in one person's override when available, then falls back safely. */
    fun dial(phone: String, packageName: String? = null): Boolean {
        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))
        if (!packageName.isNullOrBlank() && start(Intent(dial).setPackage(packageName))) {
            return true
        }
        return start(dial)
    }

    @Suppress("DEPRECATION")
    internal fun callingAppOptions(): List<CallingAppOption> {
        val probe = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+15551234567"))
        return context.packageManager.queryIntentActivities(
            probe,
            PackageManager.MATCH_DEFAULT_ONLY,
        ).asSequence()
            .map { it.activityInfo.packageName }
            .filter { it.isNotBlank() && it != context.packageName }
            .distinct()
            .map { packageName -> CallingAppOption(packageName, appLabel(packageName)) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, CallingAppOption::label))
            .toList()
    }

    /** Whether the current device still exposes a handler for this standard Android call route. */
    internal fun isCallingAppAvailable(phone: String, packageName: String?): Boolean {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))
        return canResolve(
            if (packageName.isNullOrBlank()) intent else Intent(intent).setPackage(packageName),
        )
    }

    fun defaultCallingAppLabel(): String {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+15551234567"))
        @Suppress("DEPRECATION")
        val packageName = context.packageManager.resolveActivity(
            intent,
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        return packageName?.takeIf { it != "android" }?.let(::appLabel)
            ?: context.getString(R.string.use_system_calling_app)
    }

    fun openContact(contactUri: String): Boolean = runCatching {
        Uri.parse(contactUri)
    }.getOrNull()?.let { uri ->
        start(Intent(Intent.ACTION_VIEW, uri))
    } == true

    fun openContactsApp(): Boolean {
        val contactsApp = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS)
        if (start(contactsApp)) return true
        return start(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
    }

    fun chooseCallingApp(phone: String): Boolean {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))
        return hasHandler(intent) && start(intent, chooser = true)
    }

    fun compatibleAiApps(): List<LaunchableApp> {
        return shareTargetDiscovery.compatibleAiApps()
    }

    internal fun aiProviderOptions(): List<AiProviderOption> {
        return shareTargetDiscovery.aiProviderOptions()
    }

    internal fun openAiProviderInstallPage(option: AiProviderOption): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse(option.installUrl)))

    fun webSearchApps(): List<LaunchableApp> {
        return shareTargetDiscovery.webSearchApps()
    }

    internal fun handoffQueryToAiApp(query: String, packageName: String): AiHandoffResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return AiHandoffResult.FAILED
        return when (AiProviderCatalog.handoffMode(packageName)) {
            AiHandoffMode.TEXT_SHARE -> shareQueryWithApp(cleanQuery, packageName)
            AiHandoffMode.COPY_AND_LAUNCH -> copyQueryAndLaunchApp(cleanQuery, packageName)
        }
    }

    private fun shareQueryWithApp(query: String, packageName: String): AiHandoffResult {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, query)
            .setPackage(packageName)
        return if (canResolve(intent) && start(intent)) {
            AiHandoffResult.SHARED
        } else {
            AiHandoffResult.FAILED
        }
    }

    private fun copyQueryAndLaunchApp(query: String, packageName: String): AiHandoffResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return AiHandoffResult.FAILED
        val clipboard = context.getSystemService(ClipboardManager::class.java)
            ?: return AiHandoffResult.FAILED
        if (!start(launchIntent)) return AiHandoffResult.FAILED

        clipboard.setPrimaryClip(
            ClipData.newPlainText(context.getString(R.string.ai_query_clipboard_label), query),
        )
        return AiHandoffResult.COPIED_AND_OPENED
    }

    fun shareText(text: String) = start(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), chooser = true
    )

    fun createNote(text: String): Boolean {
        val clean = text.trim()
        if (clean.isNotEmpty()) return shareText(clean)

        val modern = Intent(Intent.ACTION_CREATE_NOTE).setType("text/plain")
        val legacy = Intent("com.google.android.gms.actions.CREATE_NOTE").setType("text/plain")

        modern.takeIf(::canResolve)?.let { return start(it) }
        legacy.takeIf(::canResolve)?.let { return start(it) }

        val samsungPackage = "com.samsung.android.app.notes"
        return launchPackage(samsungPackage)
    }

    fun exportTodosToNotes(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val title = context.getString(R.string.todo_export_title, context.getString(R.string.app_name))
        return start(
            Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, title)
                .putExtra(Intent.EXTRA_TEXT, clean),
            chooser = true,
        )
    }

    internal fun createEvent(draft: CalendarDraft): Boolean {
        val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, draft.title)
            .putExtra(CalendarContract.Events.DESCRIPTION, draft.description)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, draft.allDay)
        draft.startMillis?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
        draft.endMillis?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
        return start(intent)
    }

    fun openPrivacyPolicy() = start(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL)))

    fun openLatestGitHubReleaseDownload(): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_LATEST_APK_URL)))

    fun openGitHubReleasesPage(): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_RELEASES_URL)))

    fun webSearch(query: String, preferredPackage: String? = null): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val searchIntent = normalizedWebUrl(clean)?.let { destination ->
            Intent(Intent.ACTION_VIEW, Uri.parse(destination))
        } ?: Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, clean)
        if (!preferredPackage.isNullOrBlank()) {
            val explicitSearch = Intent(searchIntent).setPackage(preferredPackage)
            if (canResolve(explicitSearch)) return start(explicitSearch)
        }
        return start(searchIntent)
    }

    private fun openFilesApp(): Boolean {
        val files = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES)
        if (canResolve(files)) return start(files)
        return start(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        )
    }

    fun openFile(result: FileSearchResult) = start(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(result.uri, result.mimeType.ifBlank { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        chooser = true,
    )

    fun openAppInfo(): Boolean = permissionSettings.openAppInfo()

    fun openAppPermissionSettings(): Boolean = permissionSettings.openAppPermissions()

    fun openNotificationAccessSettings() = start(
        ConversationNotificationStore.notificationAccessSettingsIntent(),
    )

    fun expandNotificationShade() {
        invokeStatusBar("expandNotificationsPanel")
    }

    /**
     * Opens quick settings (the control center), matching Android's split shade where a swipe on
     * the right side of the status bar opens it. Falls back to the notification shade.
     */
    fun expandQuickSettings() {
        if (!invokeStatusBar("expandSettingsPanel")) expandNotificationShade()
    }

    /** Opens the camera ready to shoot, like the system double-press shortcut. */
    fun openCamera(): Boolean =
        start(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) ||
            start(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))

    private val cameraManager by lazy {
        context.getSystemService(android.hardware.camera2.CameraManager::class.java)
    }
    private val torchCameraId: String? by lazy {
        runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                cameraManager?.getCameraCharacteristics(id)
                    ?.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    @Volatile private var torchEnabled = false
    private var torchCallbackRegistered = false

    /** Toggles the flashlight without opening any app. Needs no permission. */
    fun toggleFlashlight(): Boolean {
        val manager = cameraManager ?: return false
        val cameraId = torchCameraId ?: return false
        if (!torchCallbackRegistered) {
            torchCallbackRegistered = true
            // Keeps the state right when the torch is switched from quick settings too.
            runCatching {
                manager.registerTorchCallback(
                    object : android.hardware.camera2.CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(id: String, enabled: Boolean) {
                            if (id == cameraId) torchEnabled = enabled
                        }
                    },
                    android.os.Handler(android.os.Looper.getMainLooper()),
                )
            }
        }
        return runCatching {
            manager.setTorchMode(cameraId, !torchEnabled)
            torchEnabled = !torchEnabled
            true
        }.getOrDefault(false)
    }

    private fun invokeStatusBar(methodName: String): Boolean = runCatching {
        val statusBar = context.getSystemService("statusbar")
        statusBar.javaClass.getMethod(methodName).invoke(statusBar)
        true
    }.getOrDefault(false)

    private fun canResolve(intent: Intent): Boolean = intent.resolveActivity(context.packageManager) != null

    private fun hasHandler(intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()

    private fun start(intent: Intent, chooser: Boolean = false): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(if (chooser) Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent)
            true
        }.getOrDefault(false)
    }

    private fun startWithAnimation(intent: Intent, options: ActivityOptions): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent, options.toBundle())
            true
        }.getOrDefault(false)
    }

    private companion object {
        const val EXTRA_SETTINGS_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
        const val SAMSUNG_CLOCK_PACKAGE = "com.sec.android.app.clockpackage"
        val CLOCK_PACKAGES = listOf(
            SAMSUNG_CLOCK_PACKAGE,
            "com.google.android.deskclock",
            "com.android.deskclock",
        )

    }
}
