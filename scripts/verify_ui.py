"""Exercise the installed app on a dedicated Android test emulator."""
import argparse
from datetime import datetime, timedelta, timezone
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.hexp.campuscarpool"
LAUNCHER = PACKAGE + "/.ui.LoginActivity"
DUMP_PATH = "/sdcard/campus-carpool-verify.xml"


def res(name):
    return PACKAGE + ":id/" + name


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))


class Device:
    def __init__(self, serial, screenshots):
        if not re.fullmatch(r"emulator-\d+", serial):
            raise ValueError("Select a disposable emulator with --serial emulator-PORT.")
        self.serial = serial
        self.screenshots = screenshots

    def adb(self, *args, timeout=24):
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

    def restart(self):
        self.shell("am", "force-stop", PACKAGE)
        self.launch()

    def tree(self):
        self.shell("uiautomator", "dump", DUMP_PATH)
        return ET.fromstring(self.adb("exec-out", "cat", DUMP_PATH))

    def scroll(self, nodes, reverse=False):
        areas = [bounds(n) for n in nodes if n.get("scrollable") == "true"]
        areas = [a for a in areas if len(a) == 4 and a[3] - a[1] > 220]
        if not areas:
            return False
        left, top, right, bottom = max(areas, key=lambda a: (a[2] - a[0]) * (a[3] - a[1]))
        start = top + (bottom - top) * 4 // 5
        end = top + (bottom - top) // 5
        if reverse:
            start, end = end, start
        x = str((left + right) // 2)
        self.shell("input", "swipe", x, str(start), x, str(end), "400")
        return True

    def find(self, *, text=None, ident=None, contains=None, scroll=False, ride_meeting=None):
        deadline = time.monotonic() + 12
        for attempt in range(9):
            nodes = list(self.tree().iter("node"))
            candidates = nodes
            if ride_meeting is not None:
                cards = [n for n in nodes if n.get("clickable") == "true"
                         and any(child.get("text") == meeting_label(ride_meeting) for child in n)]
                candidates = [child for card in cards for child in card.iter("node")]
            for node in candidates:
                label = node.get("text", "")
                if ((text is not None and label != text)
                        or (ident is not None and node.get("resource-id") != ident)
                        or (contains is not None and contains not in label)):
                    continue
                area = bounds(node)
                if len(area) == 4 and area[3] - area[1] > 12:
                    return area
            if scroll and attempt < 8 and self.scroll(nodes):
                continue
            if time.monotonic() >= deadline:
                break
        last_text = [n.get("text") for n in nodes if n.get("text")]
        raise AssertionError(f"Missing {text or ident or contains!r}; visible: {last_text}")

    def tap_at(self, area):
        left, top, right, bottom = area
        self.shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def tap(self, text=None, *, ident=None, scroll=False, ride_meeting=None):
        self.tap_at(self.find(text=text, ident=ident, scroll=scroll, ride_meeting=ride_meeting))

    def expect(self, *texts, scroll=False):
        for text in texts:
            self.find(text=text, scroll=scroll)

    def absent(self, *texts, ids=()):
        nodes = list(self.tree().iter("node"))
        for text in texts:
            assert not any(n.get("text") == text for n in nodes), text
        for ident in ids:
            assert not any(n.get("resource-id") == res(ident) for n in nodes), ident

    def back(self):
        self.shell("input", "keyevent", "KEYCODE_BACK")

    def back_to_main(self):
        for _ in range(4):
            if any(n.get("resource-id") == res("nav_rides") for n in self.tree().iter("node")):
                return
            self.back()
        self.find(ident=res("nav_rides"))

    def screenshot(self, name):
        if self.screenshots is not None:
            self.screenshots.mkdir(parents=True, exist_ok=True)
            (self.screenshots / f"{name}.png").write_bytes(self.adb("exec-out", "screencap", "-p"))

    def show_login(self):
        self.restart()
        nodes = list(self.tree().iter("node"))
        if any(n.get("resource-id") == res("account_action") for n in nodes):
            self.open_account_switch()
            self.tap("切换账号", ident="android:id/button1")
        self.find(ident=res("login_action"))

    def login(self, account, *, expect_pending=False):
        self.tap(f"同学 {account}")
        self.tap(ident=res("login_action"))
        if expect_pending:
            self.expect("拼车申请提醒", "你有 1 条拼车申请待确认。")
        else:
            self.find(ident=res("nav_rides"))

    def open_account_switch(self, account=None):
        self.tap(None if account is None else f"同学 {account}", ident=res("account_action"))

    def switch_account(self, current, following, *, expect_pending=False):
        self.open_account_switch(current)
        self.tap("切换账号", ident="android:id/button1")
        self.login(following, expect_pending=expect_pending)

    def mine(self, tab):
        self.tap(ident=res("nav_account"))
        self.tap(tab, scroll=True)

    def pick_date(self):
        today = datetime.now(timezone(timedelta(hours=8))).date()
        tomorrow = today + timedelta(days=1)
        if tomorrow.month != today.month:
            self.tap(ident="android:id/next")
        day = next((n for n in self.tree().iter("node")
                    if n.get("text") == str(tomorrow.day) and n.get("content-desc")), None)
        if day is None:
            raise AssertionError(f"Date picker did not show {tomorrow}")
        self.tap_at(bounds(day))
        self.tap(ident="android:id/button1")

    def pick_time(self, hour, minute):
        self.tap(ident="android:id/toggle_mode")
        for ident, number in (("android:id/input_hour", hour), ("android:id/input_minute", minute)):
            self.tap(ident=ident)
            self.shell("input", "keyevent", "KEYCODE_MOVE_END", "KEYCODE_DEL", "KEYCODE_DEL")
            self.shell("input", "text", f"{number:02d}")
        self.tap(ident="android:id/button1")


def check_routes(device):
    device.tap(ident=res("nav_routes"))
    device.tap("选择目的地", scroll=True)
    device.tap("北京西站", ident="android:id/text1")
    device.tap("查询路线")
    device.tap("比较与保存路线", scroll=True)
    device.expect("¥36.00/人", "¥6.00/人")
    device.tap("3 人")
    device.expect("¥16.00/人", "¥6.00/人", "公共交通")
    device.screenshot("02-route-comparison")
    device.back_to_main()
    print("PASS route comparison and fare recalculation", flush=True)


def meeting_label(meeting):
    return f"集合点  {meeting}"


def publish(device, meeting):
    device.tap(ident=res("nav_rides"))
    device.tap("发布拼车")
    device.tap("选择出发地")
    device.tap("丰台校区")
    device.tap("选择目的地")
    device.tap("北京西站")
    device.tap(ident=res("publish_date"))
    device.pick_date()
    device.tap(ident=res("publish_earliest"), scroll=True)
    device.tap(ident="android:id/button1")
    device.tap(ident=res("publish_latest"), scroll=True)
    device.pick_time(15, 0)
    device.tap(ident=res("meeting_point"), scroll=True)
    device.shell("input", "text", meeting)
    device.back()
    device.tap(ident=res("publish_people"), scroll=True)
    device.tap("1 人")
    device.tap(ident=res("publish_seats"), scroll=True)
    device.tap("3 座")
    device.tap("确认发布")
    device.expect("拼车详情", meeting_label(meeting), "剩余 1 人")
    device.screenshot("02b-published-detail")
    device.back_to_main()


def search(device, with_time=True):
    device.tap(ident=res("nav_rides"))
    device.tap("筛选")
    device.tap(ident=res("origin_filter"))
    device.tap("丰台校区")
    device.tap(ident=res("place_filter"))
    device.tap("北京西站")
    device.tap("明天", scroll=True)
    if with_time:
        device.tap(ident=res("time_filter"), scroll=True)
        device.expect("开始时间")
        device.pick_time(14, 30)
        device.expect("结束时间")
        device.pick_time(15, 30)
    device.tap("收起筛选")


def open_ride(device, meeting):
    device.tap(meeting_label(meeting), scroll=True)


def apply_ride(device, meeting):
    open_ride(device, meeting)
    device.tap("申请加入")
    device.expect("待确认", "剩余 1 人")


def check_carpool(device):
    meeting = "ConfirmGate" + str(time.time_ns() % 1000000)
    publish(device, meeting)
    device.switch_account("A", "B")
    search(device)
    device.find(contains="14:30–15:00", scroll=True)
    device.screenshot("03-common-departure-window")
    apply_ride(device, meeting)
    device.back_to_main()
    device.switch_account("B", "A", expect_pending=True)
    device.tap("查看申请")
    device.expect(meeting_label(meeting))
    device.tap("确认申请", scroll=True)
    device.expect("已满", "剩余 0 人", "已确认")
    device.screenshot("04-owner-confirmation")
    device.back_to_main()
    device.switch_account("A", "B")
    alert = device.find(contains="申请已确认")
    device.screenshot("04b-result-alert")
    device.tap_at(alert)
    device.expect("拼车详情", meeting_label(meeting), "剩余 0 人")
    device.back_to_main()
    search(device, with_time=False)
    device.absent(meeting_label(meeting))
    device.restart()
    device.find(ident=res("nav_rides"))
    assert not any("申请已确认" in n.get("text", "") for n in device.tree().iter("node"))
    device.mine("我的申请")
    open_ride(device, meeting)
    device.expect("已确认", "剩余 0 人")
    print("PASS direct publication, overlapping window, confirmation and persisted seat count", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--mode", choices=("smoke", "full"), required=True)
    parser.add_argument("--screenshots", type=Path)
    args = parser.parse_args()
    device = Device(args.serial, args.screenshots)
    print("Android API", device.shell("getprop", "ro.build.version.sdk").decode().strip(), flush=True)
    if args.mode == "full" and device.shell("settings", "get", "global", "airplane_mode_on").decode().strip() != "1":
        raise AssertionError("Enable airplane mode on the test emulator before running the full flow.")
    device.show_login()
    device.screenshot("01-login")
    device.tap(ident=res("login_action"))
    device.expect("账号或密码有误，请重新输入。")
    device.login("A")
    device.expect("发布拼车", "筛选")
    device.open_account_switch("A")
    device.tap("取消", ident="android:id/button2")
    device.expect("筛选")
    check_routes(device)
    if args.mode == "full":
        check_carpool(device)
    print("PASS " + args.mode, flush=True)


if __name__ == "__main__":
    main()
