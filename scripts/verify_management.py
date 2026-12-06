"""A/B UI acceptance on a fresh, disposable emulator; never clears app data."""
import argparse
import time
from pathlib import Path
from verify_ui import Device, PACKAGE, check_routes


def absent(device, *texts, ids=()):
    nodes = list(device.tree().iter("node"))
    for text in texts:
        assert not any(n.get("text") == text for n in nodes), text
    for ident in ids:
        assert not any(n.get("resource-id") == PACKAGE + ":id/" + ident for n in nodes), ident


def mine(device, tab):
    device.tap(ident=PACKAGE + ":id/nav_account")
    device.tap(tab)


def publish(device, meeting):
    check_routes(device)
    device.tap("保存计划")
    device.tap("发起拼车")
    device.tap(ident=PACKAGE + ":id/meeting_point")
    device.shell("input", "text", meeting)
    device.back()
    device.tap("发布拼车", ident=PACKAGE + ":id/detail_action")
    device.expect("集合点  " + meeting, "剩余 1 人")
    device.back_to_main()


def restart(device):
    device.shell("am", "force-stop", PACKAGE)
    device.launch()
    device.find(ident=PACKAGE + ":id/nav_account")


def run(device):
    device.launch()
    device.login("A")
    token = str(int(time.time()) % 100000)
    cancelled_meeting = "CancelGate" + token
    publish(device, cancelled_meeting)
    device.switch_account("A", "B")
    device.tap("集合点  " + cancelled_meeting)
    device.tap("申请拼车")
    device.expect("待确认", "剩余 1 人")
    device.back_to_main()
    mine(device, "我的申请")
    absent(device, ids=("cancel_ride_action",))
    device.switch_account("B", "A")
    mine(device, "我的发布")
    device.screenshot("01-owner-cancel-button")
    device.tap(ident=PACKAGE + ":id/cancel_ride_action")
    device.expect("取消这条拼车？")
    device.tap("暂不取消")
    device.expect("招募中")
    device.tap(ident=PACKAGE + ":id/cancel_ride_action")
    device.tap("确认取消")
    device.expect("拼车已取消，历史记录已保留。", "已取消")
    absent(device, ids=("cancel_ride_action",))
    device.screenshot("02-owner-cancelled")
    device.switch_account("A", "B")
    device.expect("还没有拼车")
    absent(device, "集合点  " + cancelled_meeting)
    device.screenshot("03-cancelled-hidden-from-search")
    mine(device, "我的申请")
    device.expect("已取消", "集合点  " + cancelled_meeting)
    absent(device, ids=("withdraw_application_action",))
    device.screenshot("04-applicant-cancelled-history")
    restart(device)
    mine(device, "我的申请")
    device.expect("已取消", "集合点  " + cancelled_meeting)
    device.switch_account("B", "A")
    restart(device)
    mine(device, "我的发布")
    device.expect("已取消", "集合点  " + cancelled_meeting)
    device.tap("集合点  " + cancelled_meeting)
    device.expect("已取消", "剩余 1 人")
    absent(device, "确认申请", "申请拼车")
    device.back_to_main()
    print("PASS cancellation: owner permission, abort, search exclusion, retained applications, A/B restart", flush=True)

    meeting = "WithdrawGate" + token
    publish(device, meeting)
    device.switch_account("A", "B")
    device.tap("集合点  " + meeting)
    device.tap("申请拼车")
    device.expect("待确认", "剩余 1 人")
    device.back_to_main()
    mine(device, "我的申请")
    device.screenshot("05-applicant-withdraw-button")
    device.tap(ident=PACKAGE + ":id/withdraw_application_action")
    device.expect("撤回这条申请？")
    device.tap("暂不撤回")
    device.expect("待确认")
    device.tap(ident=PACKAGE + ":id/withdraw_application_action")
    device.tap("确认撤回")
    device.expect("申请已撤回，剩余座位不变。", "已撤回", "剩余 1 人")
    absent(device, ids=("withdraw_application_action",))
    device.screenshot("06-applicant-withdrawn")
    restart(device)
    mine(device, "我的申请")
    device.expect("已撤回", "集合点  " + meeting)
    device.switch_account("B", "A")
    mine(device, "我的发布")
    device.tap("集合点  " + meeting)
    device.expect("已撤回", "剩余 1 人")
    absent(device, "确认申请")
    device.screenshot("07-owner-withdrawn-no-confirm")
    device.back_to_main()
    restart(device)
    mine(device, "我的发布")
    device.tap("集合点  " + meeting)
    device.expect("已撤回", "剩余 1 人")
    absent(device, "确认申请")
    device.back_to_main()
    print("PASS withdrawal: applicant permission, abort, withdrawn status, owner cannot confirm, unchanged seats, A/B restart", flush=True)
    print("PASS management acceptance", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--screenshots", type=Path, required=True)
    args = parser.parse_args()
    run(Device(args.serial, args.screenshots))
