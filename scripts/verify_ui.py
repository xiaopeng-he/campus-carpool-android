"""Drive the installed Java app on a dedicated Android test emulator."""
import argparse
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.hexp.campuscarpool"
LAUNCHER = PACKAGE + "/.ui.LoginActivity"
DUMP_PATH = "/sdcard/campus-carpool-verify.xml"


class Device:
    def __init__(self, serial, screenshots):
        if not re.fullmatch(r"emulator-\d+", serial):
            raise ValueError("Select a disposable emulator with --serial emulator-PORT.")
        self.serial = serial
        self.screenshots = screenshots

    def adb(self, *args, timeout=18):
        return subprocess.run(
            ["adb", "-s", self.serial, *args], check=True, timeout=timeout,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        ).stdout

    def shell(self, *args):
        return self.adb("shell", *args)

    def launch(self):
        result = self.shell("am", "start", "-W", "-n", LAUNCHER).decode(errors="replace")
        if "Status: ok" not in result:
            raise AssertionError(result)

    def tree(self):
        self.shell("uiautomator", "dump", DUMP_PATH)
        return ET.fromstring(self.adb("exec-out", "cat", DUMP_PATH))

    def find(self, *, text=None, ident=None):
        deadline = time.monotonic() + 9
        last_text = []
        while True:
            nodes = list(self.tree().iter("node"))
            for node in nodes:
                match_text = text is None or node.get("text") == text
                match_id = ident is None or node.get("resource-id") == ident
                if match_text and match_id:
                    bounds = tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))
                    if len(bounds) == 4 and bounds[3] > bounds[1]:
                        return bounds
            last_text = [node.get("text") for node in nodes if node.get("text")]
            if time.monotonic() >= deadline:
                raise AssertionError(f"Missing {text or ident!r}; visible: {last_text}")

    def tap(self, text=None, *, ident=None):
        left, top, right, bottom = self.find(text=text, ident=ident)
        self.shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def expect(self, *texts):
        for text in texts:
            self.find(text=text)

    def back(self):
        self.shell("input", "keyevent", "KEYCODE_BACK")

    def back_to_main(self):
        navigation = PACKAGE + ":id/nav_rides"
        for _ in range(4):
            if any(node.get("resource-id") == navigation for node in self.tree().iter("node")):
                return
            self.back()
        self.find(ident=navigation)

    def screenshot(self, name):
        if self.screenshots is not None:
            self.screenshots.mkdir(parents=True, exist_ok=True)
            (self.screenshots / f"{name}.png").write_bytes(self.adb("exec-out", "screencap", "-p"))

    def login(self, account):
        self.tap(f"同学 {account}")
        self.tap(ident=PACKAGE + ":id/login_action")
        self.find(ident=PACKAGE + ":id/nav_rides")

    def open_account_switch(self, account):
        self.tap(f"同学 {account}", ident=PACKAGE + ":id/account_action")

    def switch_account(self, current, following):
        self.open_account_switch(current)
        self.tap("切换账号", ident="android:id/button1")
        self.find(ident=PACKAGE + ":id/login_action")
        self.login(following)

    def logout(self):
        self.tap(ident=PACKAGE + ":id/nav_account")
        self.tap("退出登录")
        self.find(ident=PACKAGE + ":id/login_action")


def check_routes(device):
    device.tap(ident=PACKAGE + ":id/nav_places")
    device.tap("北京西站")
    device.tap("比较交通方案")
    device.expect("¥36.00/人", "¥6.00/人")
    device.tap(ident=PACKAGE + ":id/date_field")
    device.tap("确定", ident="android:id/button1")
    device.find(ident="android:id/hours")
    device.tap("确定", ident="android:id/button1")
    device.tap("3 人")
    device.expect("¥16.00/人", "¥6.00/人", "公共交通")
    device.screenshot("02-route-comparison")
    print("PASS route comparison and fare recalculation", flush=True)


def check_carpool(device):
    meeting = "East Gate " + str(int(time.time()) % 100000)
    meeting_label = f"集合点  {meeting}"
    device.tap("保存计划")
    device.expect("计划详情", "¥16.00/人")
    device.tap("发起拼车")
    device.tap(ident=PACKAGE + ":id/meeting_point")
    device.shell("input", "text", meeting.replace(" ", "%s"))
    device.back()
    device.tap("发布拼车", ident=PACKAGE + ":id/detail_action")
    device.expect(meeting_label, "剩余 1 人")
    device.back_to_main()
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.expect("已发布")
    device.switch_account("A", "B")

    device.tap(ident=PACKAGE + ":id/nav_account")
    device.expect("还没有计划")
    device.tap(ident=PACKAGE + ":id/nav_rides")
    device.tap(ident=PACKAGE + ":id/origin_filter")
    device.tap("丰台校区", ident="android:id/text1")
    device.tap(ident=PACKAGE + ":id/place_filter")
    device.tap("北京西站", ident="android:id/text1")
    device.tap(ident=PACKAGE + ":id/date_filter")
    device.tap("确定", ident="android:id/button1")
    device.tap(ident=PACKAGE + ":id/time_filter")
    device.expect("开始时间")
    device.tap("确定", ident="android:id/button1")
    device.expect("结束时间")
    device.tap("确定", ident="android:id/button1")
    device.expect("14:00–15:00", "丰台校区 → 北京西站", meeting_label)
    if not any(node.get("text", "").startswith("共同出发  ") and node.get("text").endswith("14:00")
               for node in device.tree().iter("node")):
        raise AssertionError("Expected the legacy ride's 14:00 shared departure time.")
    device.screenshot("03-ride-search")
    device.tap(ident=PACKAGE + ":id/seats_filter")
    device.tap("至少 2 个空位", ident="android:id/text1")
    device.expect("没有符合条件的拼车")
    device.tap(ident=PACKAGE + ":id/seats_filter")
    device.tap("仅看有空位", ident="android:id/text1")
    device.tap(meeting_label)
    device.tap("申请拼车")
    device.expect("待确认", "剩余 1 人")
    device.screenshot("03-application-pending")
    print("PASS publication, filters, plan isolation and pending application", flush=True)

    device.back()
    device.switch_account("B", "A")
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.tap("我的发布")
    device.tap(meeting_label)
    device.tap("确认申请")
    device.expect("已满", "剩余 0 人", "已确认")
    device.screenshot("04-owner-confirmation")
    device.back()
    device.switch_account("A", "B")
    device.expect("暂无有空位的拼车")
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.tap("我的申请")
    device.expect("已确认", meeting_label)
    print("PASS confirmed application and full ride", flush=True)

    device.shell("am", "force-stop", PACKAGE)
    device.launch()
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.tap("我的申请")
    device.tap(meeting_label)
    device.expect("已确认", "剩余 0 人")
    device.back()
    device.logout()
    device.login("A")
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.expect("已发布")
    device.tap("我的发布")
    device.tap(meeting_label)
    device.expect("剩余 0 人")
    print("PASS both accounts recovered persisted records after force-stop", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--mode", choices=("smoke", "full"), required=True)
    parser.add_argument("--screenshots", type=Path)
    args = parser.parse_args()
    device = Device(args.serial, args.screenshots)
    print("Android API", device.shell("getprop", "ro.build.version.sdk").decode().strip(), flush=True)
    if args.mode == "full":
        airplane = device.shell("settings", "get", "global", "airplane_mode_on").decode().strip()
        if airplane != "1":
            raise AssertionError("Enable airplane mode on the test emulator before running the full flow.")
        print("Airplane mode enabled", flush=True)
    device.shell("am", "force-stop", PACKAGE)
    device.launch()
    device.find(ident=PACKAGE + ":id/login_action")
    device.screenshot("01-login")
    device.tap(ident=PACKAGE + ":id/login_action")
    device.expect("账号或密码有误，请重新输入。")
    device.login("A")
    device.expect("筛选拼车")
    device.open_account_switch("A")
    device.tap("取消", ident="android:id/button2")
    device.expect("筛选拼车")
    check_routes(device)
    if args.mode == "full":
        check_carpool(device)
    print("PASS " + args.mode, flush=True)


if __name__ == "__main__":
    main()
