"""Inspect placement hook contracts in a SystemUI APK, directly from DEX (no jadx/root needed).

Usage: python tools/inspect_contracts.py path/to/MiuiSystemUI.apk
Only structural compatibility is checked; a pass is not device verification.
"""
import argparse
import json
import struct
import zipfile


class Dex:
    def __init__(self, data):
        if not data.startswith(b"dex\n"):
            raise ValueError("Not a DEX file")
        self.data = data
        self.strings = []
        count, offset = struct.unpack_from("<II", data, 0x38)
        for index in range(count):
            address = self.u32(offset + 4 * index)
            _, address = self.uleb(address)
            end = data.index(b"\0", address)
            self.strings.append(data[address:end].decode("utf-8", errors="replace"))
        count, offset = struct.unpack_from("<II", data, 0x40)
        self.types = [self.strings[self.u32(offset + 4 * i)] for i in range(count)]
        self.protos = []
        count, offset = struct.unpack_from("<II", data, 0x48)
        for i in range(count):
            _, result, parameters = struct.unpack_from("<III", data, offset + 12 * i)
            args = [] if not parameters else [self.types[self.u16(parameters + 4 + 2 * n)]
                for n in range(self.u32(parameters))]
            self.protos.append("(" + "".join(args) + ")" + self.types[result])
        self.fields = []
        count, offset = struct.unpack_from("<II", data, 0x50)
        for i in range(count):
            owner, type_id, name = struct.unpack_from("<HHI", data, offset + 8 * i)
            self.fields.append((self.types[owner], self.strings[name], self.types[type_id]))
        self.methods = []
        count, offset = struct.unpack_from("<II", data, 0x58)
        for i in range(count):
            owner, proto, name = struct.unpack_from("<HHI", data, offset + 8 * i)
            self.methods.append((self.types[owner], self.strings[name], self.protos[proto]))

    def u16(self, offset):
        return struct.unpack_from("<H", self.data, offset)[0]

    def u32(self, offset):
        return struct.unpack_from("<I", self.data, offset)[0]

    def uleb(self, offset):
        value = shift = 0
        while True:
            byte = self.data[offset]
            offset += 1
            value |= (byte & 0x7f) << shift
            if not byte & 0x80:
                return value, offset
            shift += 7
            if shift > 35:
                raise ValueError("Malformed ULEB128")

    def definitions(self):
        """Use class_data, not references: a referenced method might not exist in this APK."""
        result = {"methods": set(), "fields": set()}
        count, start = struct.unpack_from("<II", self.data, 0x60)
        for i in range(count):
            address = self.u32(start + i * 32 + 24)
            if not address:
                continue
            sizes = []
            for _ in range(4):
                size, address = self.uleb(address)
                sizes.append(size)
            for group, size in enumerate(sizes):
                member_index = 0
                for _ in range(size):
                    delta, address = self.uleb(address)
                    member_index += delta
                    _, address = self.uleb(address)  # access flags
                    if group >= 2:
                        _, address = self.uleb(address)  # code offset
                        result["methods"].add(self.methods[member_index])
                    else:
                        result["fields"].add(self.fields[member_index])
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--framework", help="Optional matching framework.jar for native-header framework contracts")
    arguments = parser.parse_args()
    found = {"methods": set(), "fields": set()}
    with zipfile.ZipFile(arguments.apk) as archive:
        for name in archive.namelist():
            if name.startswith("classes") and name.endswith(".dex"):
                definitions = Dex(archive.read(name)).definitions()
                for kind in found:
                    found[kind].update(definitions[kind])

    def host(path):
        return "L" + path.replace(".", "/") + ";"

    factory = host("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel$$ExternalSyntheticLambda0")
    strategy = host("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
    stack = host("com.miui.systemui.notification.view.strategy.KeyguardNotificationStackStateStrategy")
    info = host("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
    vm = host("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
    state_map = host("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel$currentsStackState_delegate$lambda$38$$inlined$map$1")
    state = host("com.miui.systemui.notification.data.KeyguardNotificationState")
    count = host("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder$bind$2$2$resolvedMaxNotifications$1")
    keyguard = host("com.android.systemui.keyguard.domain.interactor.KeyguardInteractor")
    required_methods = [
        (state_map, "collect", "(Lkotlinx/coroutines/flow/FlowCollector;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;"),
        (factory, "invoke", "()Ljava/lang/Object;"),
        (vm, "positionWithoutMinScrollRange", "(F)F"),
        (strategy, "calculateTargetYPosition", "(" + info + ")F"),
        (strategy, "calculateTargetYPosition", "(" + info * 2 + ")F"),
        (stack, "calculateTargetYPosition", "(" + info + ")F"),
        (stack, "calculateTargetYPosition", "(" + info * 2 + ")F"),
        (count, "invoke", "(" + "Ljava/lang/Object;" * 4 + ")Ljava/lang/Object;"),
        (host("com.android.systemui.shade.NotificationPanelViewController"), "getKeyguardNotificationStaticPadding", "()I"),
        (host("com.android.systemui.keyguard.ui.viewmodel.KeyguardRootViewModel"), "onNotificationContainerBoundsChanged", "(FZ)V"),
        (host("com.android.keyguard.injector.KeyguardClockInjector"), "getClockBottom", "()I"),
        (host("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder$$ExternalSyntheticLambda0"), "invoke", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
    ]
    required_fields = [
        (state_map, "$r8$classId", "I"),
        (state, "LIST", state), (state, "NUMBER", state),
        (info, "isNotifEmpty", "Z"),
        (factory, "f$0", "Ldagger/Lazy;"), (factory, "f$1", "Ldagger/Lazy;"),
        (factory, "f$2", host("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel")),
        (keyguard, "notificationContainerBounds$delegate", "Lkotlin/Lazy;"),
        (vm, "settingsRepository", host("com.miui.systemui.notification.data.repository.MiuiKeyguardNotificationSettingsRepository")),
    ]
    row = host("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
    view = host("com.android.systemui.statusbar.notification.row.ExpandableView")
    algorithm = host("com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm")
    stacking = host("com.miui.systemui.notification.domain.interactor.NotificationStackingInteractor")
    view_base = host("com.miui.systemui.notification.row.ExpandableViewBase")
    row_info = host("com.miui.systemui.notification.view.NotificationRowStackingInfo")
    calculator = host("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculator")
    panel = host("com.android.keyguard.panel.KeyguardPanelViewController")
    gxzw = host("com.miui.keyguard.biometrics.fod.MiuiGxzwUtils")
    required_methods += [
        (algorithm, "getGapHeightForChild", "(" + view * 2 + ")F"),
        (algorithm, "getGapForLocation", "(FZZ)F"),
        (calculator, "isShowable", "(" + view + "Z)Z"),
        (row, "getEntry", "()Lcom/android/systemui/statusbar/notification/collection/NotificationEntry;"),
        (row, "setSaveSpaceOnLockscreen", "(Z)V"),
        (row, "isPromotedOngoing", "()Z"),
        (host("com/android/systemui/statusbar/notification/collection/NotificationEntry"), "isStickyAndNotDemoted", "()Z"),
        (host("com.miui.systemui.widget.PropertiesFrameLayout"), "getMinHeight", "(Z)I"),
        (host("com.miui.systemui.interfacesmanager.InterfacesImplManager"), "getImpl", "(Ljava/lang/Class;)Ljava/lang/Object;"),
        (host("com.android.keyguard.injector.KeyguardPanelViewInjector"), "getKeyguardPanelViewController", "()" + panel),
        (gxzw, "caculateGxzwIconSize", "(Landroid/content/Context;)V"),
        (host("com.miui.systemui.util.BaseKeyguardUtils"), "isGxzwLowPosition", "()Z"),
        (stacking, "calculateStackingInfo", "(" + view_base + "FFZF)" + row_info),
        (stacking, "updateChildStackingInfo", "(" + view_base + "FF)" + row_info),
        (stacking, "updateParentStackingInfo", "(" + view_base + "FF)" + row_info),
        (stacking, "handleHeader", "(FFFF)" + row_info),
        (stacking, "calculateKeyguardNotifTop", "(FFF)F"),
        (host("com.miui.systemui.notification.view.animator.NormalNotificationsVisibleAnimatorImpl"), "updateAlpha", "(FZ)V"),
        (host("com.miui.systemui.notification.view.NotificationNumStateView"), "setNumStateAlpha", "(F)V"),
    ]
    required_fields += [
        (algorithm, "mHostView", host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")),
        (host("com.android.systemui.statusbar.notification.collection.ListEntry"), "bucket", "I"),
        (calculator, "saveSpaceOnLockscreen", "Z"),
        (gxzw, "GXZW_ICON_Y", "I"), (gxzw, "mGxzwIconYOffset", "I"),
        (host("com.miui.utils.configs.MiuiConfigs"), "GXZW_SENSOR", "Z"),
        (row_info, "EMPTY", row_info),
    ]
    # alpha07 optional observation transaction: verify diagnostic entry points too.
    clock_panel = host("com.android.keyguard.panel.KeyguardPanelViewController")
    clock = host("com.android.keyguard.clock.KeyguardClockContainer")
    helper = host("com.android.keyguard.clock.animation.AnimationHelper")
    tracker = host("com.android.keyguard.clock.animation.AnimationTracker")
    clock_listener = host("com.android.keyguard.clock.KeyguardClockContainer$miuiClockInfoListener$1")
    status_listener = host("com.android.keyguard.panel.KeyguardPanelViewController$statusBarStateControllerCallback$1")
    required_methods += [
        (vm, "getOnUpdateChildSampleStackInfo", "()Lcom/miui/coroutines/syncflow/SynchronousStateFlow;"),
        (clock_panel, "access$updateNotificationState", "(" + clock_panel + "Z)V"),
        (status_listener, "onStateChanged", "(I)V"),
        (clock, "doAnimationToAod", "(ZZZ" + tracker + ")V"),
        (helper, "doAnimationToNotification", "(ZZ)V"),
        (helper, "doAnimationToAod", "(ZZZZ" + tracker + ")V"),
        (clock_listener, "clockChange", "(Z)V"),
        (calculator, "computeHeight", "(" + host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout") + "IF)F"),
    ]
    required_fields += [(clock_panel, name, "Z") for name in ("hasVisibleNotification", "hasNotification")]
    required_fields += [(clock, name, "Z") for name in ("mHasNotification", "mToAod")]
    required_fields += [(helper, name, "Z") for name in ("mHasNotification", "sToAod")]
    required_fields += [
        (clock_listener, "this$0", clock), (status_listener, "this$0", clock_panel),
        (clock, "mAnimationHelper", helper),
        (helper, "mClockAnima", host("com.android.keyguard.clock.animation.ClockBaseAnimation")),
        (clock, "keyguardClockNotifInteractor", host("com.android.keyguard.interactor.KeyguardClockNotifInteractor")),
    ]
    # Owner lookup. Alpha09 no longer depends on alpha08's screen-rebind/busy hooks.
    scroll_layout = host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
    scroll_injector = host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutInjector")
    scroll_controller = host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerInjectorImpl")
    required_fields += [
        (vm, "notifContainerRefactor", "Ldagger/Lazy;"),
        (host("com.miui.systemui.notification.view.NotificationContainerRefactorImpl"), "nssl", "Ldagger/Lazy;"),
    ]
    # alpha09 native-header icon rules and group restoration contracts.
    header = host("com.android.systemui.statusbar.notification.row.wrapper.NotificationHeaderViewWrapper")
    image_util = host("com.android.systemui.statusbar.notification.utils.NotifImageUtil")
    expanded = host("com.android.systemui.statusbar.notification.ExpandedNotification")
    row_injector = host("com.android.systemui.statusbar.notification.row.ExpandableViewInjector")
    required_methods += [
        (header, "resolveHeaderViews", "()V"),
        (host("com.miui.systemui.notification.NotificationSettingsHelper"), "showGoogleStyle", "()Z"),
        (image_util, "shouldSubstituteSmallIcon", "(" + expanded + ")Z"),
        (image_util, "applyAppIconAllowCustom", "(Landroid/content/Context;" + expanded + "Landroid/widget/ImageView;Z)V"),
        (row_injector, "resetGroupBackgroundStackingInfo", "(" + row + ")V"),
        (row_injector, "applyViewStackingInfo", "(" + view + row_info + "FFFF)V"),
        (row_injector, "updateHeaderStackingInfo", "(F" + row_info + row + "F)V"),
        (row_injector, "updateDimmingAndVisible", "(" + row_info + ")V"),
        (scroll_layout, "onInterceptTouchEventScroll", "(Landroid/view/MotionEvent;)Z"),
        (scroll_layout, "onScrollTouch", "(Landroid/view/MotionEvent;)Z"),
    ]
    binder = host("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder")
    count_parent = host("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder$bind$2$2")
    refactor = host("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
    ambient = host("com.android.systemui.statusbar.notification.stack.AmbientState")
    size_injector = host("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculatorInjector")
    required_methods += [(count_parent, "invokeSuspend", "(Ljava/lang/Object;)Ljava/lang/Object;")]
    required_fields += [
        (count_parent, "this$0", binder),
        (binder, "notifContainerViewModel", vm),
        (vm, "keyguardRepository", "Ldagger/Lazy;"),
        (state_map, "this$0", vm),
        (host("com.miui.systemui.keyguard.data.repository.MiuiKeyguardRepositoryImpl"), "keyguardInteractor", "Ldagger/Lazy;"),
        (refactor, "notificationStackSizeCalculator", "Ldagger/Lazy;"),
        (refactor, "nsslControllerInjector", "Ldagger/Lazy;"),
        (calculator, "notificationStackSizeCalculatorInjector", size_injector),
        (size_injector, "notifContainerViewModel", "Ldagger/Lazy;"),
        (scroll_layout, "mAmbientState", ambient),
        (scroll_layout, "mShouldUseSplitNotificationShade", "Z"),
        (scroll_controller, "foldNotifManager", "Ldagger/Lazy;"),
        (host("com.android.systemui.statusbar.notification.history.FoldNotifManagerImpl"), "isShowingFold", "Z"),
        (strategy, "view", refactor),
        (stack, "view", refactor),
        (stacking, "notifContainerRefactor", "Ldagger/Lazy;"),
        (stacking, "ambientState", "Ldagger/Lazy;"),
        (ambient, "mStatusBarState", "I"),
        (ambient, "mDozing", "Z"),
        (ambient, "mFractionToShade", "F"),
        (ambient, "mBypassController", host("com.android.systemui.statusbar.phone.KeyguardBypassController")),
    ]
    host_flow = host("kotlinx.coroutines.flow.Flow")
    combine_result = host("kotlinx.coroutines.flow.FlowKt__ZipKt$combine$$inlined$combineUnsafe$FlowKt__ZipKt$1")
    required_methods += [
        (host("kotlinx.coroutines.flow.FlowKt"), "combine", "(" + host_flow * 3 + "Lkotlin/jvm/functions/Function4;)" + combine_result),
        (host("kotlinx.coroutines.flow.FlowKt"), "combine", "(" + host_flow * 5 + "Lkotlin/jvm/functions/Function6;)" + combine_result),
        (host("kotlinx.coroutines.flow.StateFlowKt"), "MutableStateFlow", "(Ljava/lang/Object;)Lkotlinx/coroutines/flow/StateFlowImpl;"),
        (host("com.android.systemui.statusbar.phone.KeyguardBypassController"), "getBypassEnabled", "()Z"),
    ]
    # alpha10: optional read-only geometry observation, separate installation transaction.
    clock_interactor = host("com.android.keyguard.interactor.KeyguardClockNotifInteractor")
    clock_result = host("com.miui.interfaces.keyguard.data.ClockResult")
    status_info = host("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
    geometry_methods = [
        (scroll_layout, "setOwnScrollY", "(ZZZI)V"),
        (scroll_layout, "updateTopPadding", "(FZ)V"),
        (refactor, "updateStackNotificationScrollY", "(FI)V"),
        (refactor, "updateStackNotifTopWithAnimation", "(F)V"),
        (clock_interactor, "setNotifY", "(F)" + clock_result),
        (clock_interactor, "calculateClockSqueezeInternal", "()" + clock_result),
        (clock, "notifStateChange", "(FZ" + host("com.miui.systemui.notification.data.repository.NotificationTopChangeType") + ")V"),
        (calculator, "computeHeight", "(" + scroll_layout + "IF)F"),
        (vm, "positionWithoutMinScrollRange", "(F)F"),
    ]
    for mode in ("List", "Stack", "Number"):
        owner = host(f"com.miui.systemui.notification.view.strategy.KeyguardNotification{mode}StateStrategy")
        geometry_methods += [(owner, "calculateTargetYPosition", "(" + status_info * count + ")F") for count in (1, 2)]
    required_methods += [item for item in geometry_methods if item not in required_methods]
    missing = [" ".join(item) for item in required_methods if item not in found["methods"]]
    missing += [" ".join(item) for item in required_fields if item not in found["fields"]]
    framework_missing = []
    if arguments.framework:
        framework = {"methods": set(), "fields": set()}
        with zipfile.ZipFile(arguments.framework) as archive:
            for name in archive.namelist():
                if name.startswith("classes") and name.endswith(".dex"):
                    definitions = Dex(archive.read(name)).definitions()
                    for kind in framework:
                        framework[kind].update(definitions[kind])
        row_icon = host("com.android.internal.widget.NotificationRowIconView")
        framework_missing += [" ".join(item) for item in (
            (row_icon, "adjustViewForIconStyle", "()V"),
            (row_icon, "restoreBackground", "()V"),
            (row_icon, "restoreColors", "()V"),
        ) if item not in framework["methods"]]
        framework_missing += [" ".join(item) for item in (
            (row_icon, "mAppIcon", "Landroid/graphics/drawable/Drawable;"),
            (row_icon, "mOriginalPadding", "Landroid/graphics/Rect;"),
        ) if item not in framework["fields"]]
    print(json.dumps({"structural_contract": "PASS" if not missing else "FAIL",
                      "required_members": len(required_methods) + len(required_fields),
                      "missing": missing,
                      "framework_contract": ("PASS" if not framework_missing else "FAIL") if arguments.framework else "NOT_CHECKED",
                      "framework_missing": framework_missing,
                      "device_verified": False}, indent=2))
    raise SystemExit(bool(missing or framework_missing))


if __name__ == "__main__":
    main()
