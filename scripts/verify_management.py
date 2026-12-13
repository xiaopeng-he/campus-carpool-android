"""Verify cancellation and withdrawal through the v1.5 user interface."""
import argparse
from pathlib import Path
import time

from verify_ui import Device, apply_ride, meeting_label, open_ride, publish, res, search


def requested_ride(device, meeting):
    publish(device, meeting)
    device.switch_account("A", "B")
    search(device, with_time=False)
    apply_ride(device, meeting)
    device.back_to_main()


def check_cancel(device, meeting):
    requested_ride(device, meeting)
    device.mine("我的申请")
    device.absent(ids=("cancel_ride_action",))
    device.switch_account("B", "A", expect_pending=True)
    device.tap("稍后处理")
    device.restart()
    device.expect("拼车申请提醒")
    device.tap("稍后处理")
    device.mine("我的发布")
    device.expect("1 条申请待确认", scroll=True)
    device.tap(ident=res("cancel_ride_action"), scroll=True, ride_meeting=meeting)
    device.expect("取消这条拼车？")
    device.tap("暂不取消")
    device.expect("招募中")
    device.tap(ident=res("cancel_ride_action"), scroll=True, ride_meeting=meeting)
    device.tap("确认取消")
    device.expect("已取消", scroll=True)
    device.screenshot("01-owner-cancelled")
    device.switch_account("A", "B")
    search(device, with_time=False)
    device.absent(meeting_label(meeting))
    device.restart()
    device.mine("我的申请")
    open_ride(device, meeting)
    device.expect("已取消", "剩余 1 人")
    device.absent("确认申请", "申请加入")
    device.screenshot("02-applicant-cancelled-history")
    device.back_to_main()
    device.switch_account("B", "A")
    print("PASS owner cancellation, search exclusion and saved applicant history", flush=True)


def check_withdraw(device, meeting):
    requested_ride(device, meeting)
    device.mine("我的申请")
    device.tap(ident=res("withdraw_application_action"), scroll=True, ride_meeting=meeting)
    device.expect("撤回这条申请？")
    device.tap("暂不撤回")
    device.expect("待确认")
    device.tap(ident=res("withdraw_application_action"), scroll=True, ride_meeting=meeting)
    device.tap("确认撤回")
    device.expect("已撤回", scroll=True)
    device.screenshot("03-applicant-withdrawn")
    device.switch_account("B", "A")
    device.restart()
    device.mine("我的发布")
    open_ride(device, meeting)
    device.expect("已撤回", "剩余 1 人")
    device.absent("确认申请")
    device.screenshot("04-owner-withdrawn-no-confirm")
    print("PASS withdrawal, persisted history, unchanged seats and disabled confirmation", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--screenshots", type=Path)
    args = parser.parse_args()
    device = Device(args.serial, args.screenshots)
    device.show_login()
    device.login("A")
    token = str(time.time_ns() % 1000000)
    check_cancel(device, "CancelGate" + token)
    check_withdraw(device, "WithdrawGate" + token)
    print("PASS management acceptance", flush=True)


if __name__ == "__main__":
    main()
