package com.hexp.campuscarpool.ui;

import android.os.Bundle;
import android.widget.LinearLayout;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.RideGroup;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

import java.util.ArrayList;
import java.util.List;

public final class RideGroupActivity extends BaseActivity {
    private LinearLayout content;
    private long rideId;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        rideId = getIntent().getLongExtra(PhaseTwoNavigation.RIDE_ID, 0);
        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));
        LinearLayout header = findViewById(R.id.detail_header);
        Ui.fit(header, Ui.button(this, "返回", false, view -> finish()));
        Ui.weight(header, Ui.text(this, "同行小群", 22, Ui.INK, true));
        content = findViewById(R.id.detail_content);
    }

    @Override protected void onResume() {
        super.onResume();
        if (content == null || !requireSession()) return;
        query(service -> {
            CommunityService community = service.community();
            return new GroupPage(community.getRideGroup(rideId), community.listGroupMessages(rideId));
        }, this::showGroup, error -> {
            content.removeAllViews();
            Ui.empty(content, "无法打开小群", error);
        });
    }

    private void showGroup(GroupPage page) {
        content.removeAllViews();
        Ride ride = page.group().ride();
        Ui.heading(content, ride.cancelled() ? "已取消" : "集合信息");
        Ui.caption(content, "集合点  " + ride.meetingPoint());
        Ui.caption(content, TripTime.displayWindow(ride.departureAt(), ride.latestDepartureAt()));
        List<String> members = new ArrayList<>();
        for (String member : page.group().memberIds()) members.add(session.displayNameFor(member));
        Ui.caption(content, "成员  " + String.join("、", members));
        Ui.heading(content, "集合消息");
        if (page.messages().isEmpty()) {
            Ui.caption(content, "还没有集合消息");
            return;
        }
        for (GroupMessage message : page.messages()) {
            LinearLayout card = Cards.listCard(this, session.displayNameFor(message.senderId()),
                    TripTime.display(message.createdAt()), false);
            switch (message.messageType()) {
                case TEXT -> Ui.caption(card, message.text());
                case PHOTO -> Ui.caption(card, "集合照片");
                case LOCATION -> Ui.caption(card, "位置  " + message.latitude() + "，" + message.longitude());
            }
            if (message.messageType() != MessageType.TEXT
                    && message.text() != null) Ui.caption(card, message.text());
            Ui.block(content, card);
        }
    }

    private record GroupPage(RideGroup group, List<GroupMessage> messages) {}
}
