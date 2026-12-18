package com.hexp.campuscarpool.data;

import android.util.Base64;

import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.RideGroup;
import com.hexp.campuscarpool.domain.GroupDraft;

import java.io.File;
import java.nio.file.Files;

import com.hexp.campuscarpool.BuildConfig;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.RidePreferences;
import com.hexp.campuscarpool.domain.RideSearch;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.ApplicationUpdate;
import com.hexp.campuscarpool.domain.TripRecords.AppliedRide;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Uses the shared backend for carpool operations in the two-device build. */
public final class SharedCarpoolService extends CarpoolService {
    private final String authorization;
    private final Clock clock;

    public SharedCarpoolService(CarpoolStore store, String account, Clock clock) {
        super(store, account, clock);
        this.clock = clock;
        byte[] credentials = (account + ":" + Session.DEMO_PASSWORD).getBytes(StandardCharsets.UTF_8);
        authorization = "Basic " + Base64.encodeToString(credentials, Base64.NO_WRAP);
    }

    @Override public long publishGroupRide(String originId, String placeId, long departureAt,
            long latestDepartureAt, String meetingPoint, int people, int occupied,
            RidePreferences preferences, String requestId) {
        JSONObject body = payload("originId", originId, "placeId", placeId, "departureAt", departureAt,
                "latestDepartureAt", latestDepartureAt, "meetingPoint", meetingPoint, "people", people,
                "occupied", occupied, "window", preferences.window().name(), "air", preferences.air().name(),
                "luggage", preferences.luggage().name(), "note", preferences.note(), "requestId", requestId);
        return call("publish", body, response -> response.getLong("result"));
    }

    @Override public List<RideSearch.Match> searchMatchingRides(RideSearch.Criteria criteria) {
        return RideSearch.match(list("list", new JSONObject(), SharedCarpoolService::ride), criteria, clock.millis());
    }

    @Override public Ride getRide(long rideId) {
        return call("ride", record(rideId), response -> ride(response.getJSONObject("result")));
    }

    @Override public List<Ride> listMyRides() {
        return list("my-rides", new JSONObject(), SharedCarpoolService::ride);
    }

    @Override public Map<Long, Integer> pendingApplicationsForMyRides() {
        return call("pending", new JSONObject(), response -> {
            JSONObject counts = response.getJSONObject("result");
            Map<Long, Integer> pending = new LinkedHashMap<>();
            for (Iterator<String> keys = counts.keys(); keys.hasNext();) {
                String ride = keys.next();
                pending.put(Long.parseLong(ride), counts.getInt(ride));
            }
            return pending;
        });
    }

    @Override public List<ApplicationUpdate> applicationUpdates() {
        return list("updates", new JSONObject(), item -> new ApplicationUpdate(
                application(item), item.getString("placeId"), item.getLong("departureAt"),
                item.getInt("cancelled") != 0));
    }

    @Override public Application getMyApplication(long rideId) {
        return call("my-application", record(rideId), response ->
                response.isNull("result") ? null : application(response.getJSONObject("result")));
    }

    @Override public List<AppliedRide> listMyApplications() {
        return list("my-applications", new JSONObject(), item -> new AppliedRide(
                ride(item.getJSONObject("ride")), application(item.getJSONObject("application"))));
    }

    @Override public List<Application> listRideApplications(long rideId) {
        return list("ride-applications", record(rideId), SharedCarpoolService::application);
    }

    @Override public long apply(long rideId) {
        return call("apply", record(rideId), response -> response.getLong("result"));
    }

    @Override public void confirm(long applicationId) {
        call("confirm", record(applicationId), response -> null);
    }

    @Override public void cancelRide(long rideId) {
        call("cancel", record(rideId), response -> null);
    }

    @Override public void withdrawApplication(long applicationId) {
        call("withdraw", record(applicationId), response -> null);
    }

    public record GroupSnapshot(RideGroup group, List<GroupMessage> messages) {}

    public GroupSnapshot group(long rideId) {
        return call("group", record(rideId), response -> {
            JSONObject data = response.getJSONObject("result");
            JSONArray ids = data.getJSONArray("members");
            List<String> members = new ArrayList<>();
            for (int i = 0; i < ids.length(); i++) members.add(ids.getString(i));
            JSONArray history = data.getJSONArray("messages");
            List<GroupMessage> messages = new ArrayList<>();
            for (int i = 0; i < history.length(); i++) {
                JSONObject row = history.getJSONObject(i);
                messages.add(new GroupMessage(row.getLong("id"), rideId, row.getString("senderId"),
                        MessageType.valueOf(row.getString("kind")), row.optString("text", null),
                        row.optString("digest", null),
                        row.isNull("latitude") ? null : row.getDouble("latitude"),
                        row.isNull("longitude") ? null : row.getDouble("longitude"), row.getLong("createdAt")));
            }
            return new GroupSnapshot(new RideGroup(ride(data.getJSONObject("ride")), members), messages);
        });
    }

    public long sendMessage(long rideId, GroupDraft draft, File photo) {
        JSONObject body = payload("id", rideId, "kind", draft.messageType().name(), "text", draft.text(),
                "latitude", draft.latitude(), "longitude", draft.longitude());
        if (draft.messageType() == MessageType.PHOTO) {
            if (photo == null || !photo.isFile() || photo.length() > 4194304)
                throw new RuleViolation("请重新选择一张 4 MB 以内的照片。");
            try {
                body.put("photo", Base64.encodeToString(Files.readAllBytes(photo.toPath()), Base64.NO_WRAP));
            } catch (IOException | JSONException failure) {
                throw new RuleViolation("无法读取照片，请重新选择。");
            }
        }
        return call("group-send", body, response -> response.getLong("result"));
    }

    public File groupPhoto(GroupMessage message, File cache) {
        String digest = message.photoPath();
        if (digest == null || !digest.matches("[0-9a-f]{64}")) throw new RuleViolation("照片无效。");
        File file = new File(cache, "group-" + digest + ".jpg");
        if (file.isFile()) return file;
        byte[] bytes = call("group-photo", payload("id", message.rideId(), "messageId", message.id()),
                response -> Base64.decode(response.getString("result"), Base64.DEFAULT));
        try {
            File temp = File.createTempFile("group", ".tmp", cache);
            try {
                Files.write(temp.toPath(), bytes);
                Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                temp.delete();
            }
            return file;
        } catch (IOException failure) {
            android.util.Log.w("SharedCarpool", "cache", failure);
            throw new RuleViolation("无法缓存群照片。");
        }
    }

    private <T> List<T> list(String action, JSONObject body, Decode<T> decoder) {
        return call(action, body, response -> {
            JSONArray items = response.getJSONArray("result");
            List<T> values = new ArrayList<>(items.length());
            for (int i = 0; i < items.length(); i++) values.add(decoder.read(items.getJSONObject(i)));
            return values;
        });
    }

    private <T> T call(String action, JSONObject body, Decode<T> decoder) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(BuildConfig.SHARED_CARPOOL_URL + "/api/" + action)
                    .openConnection();
            connection.setConnectTimeout(2000);
            connection.setReadTimeout(4500);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", authorization);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(data.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(data);
            }
            boolean ok = connection.getResponseCode() == HttpURLConnection.HTTP_OK;
            InputStream stream = ok ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new RuleViolation("共享后端返回了错误，请检查电脑上的服务。");
            try (stream; ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[4096];
                int count;
                while ((count = stream.read(chunk)) != -1) buffer.write(chunk, 0, count);
                JSONObject response = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
                if (!ok) throw new RuleViolation(response.optString("error", "共享后端暂时无法处理请求。"));
                return decoder.read(response);
            }
        } catch (IOException offline) {
            android.util.Log.w("SharedCarpool", action, offline);
            throw new RuleViolation("连不上共享后端，请先在电脑上启动双模拟器后端，然后重试。");
        } catch (JSONException | IllegalArgumentException invalid) {
            throw new RuleViolation("共享后端返回的数据无法读取，请检查正在运行的后端版本。");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static JSONObject record(long id) {
        return payload("id", id);
    }

    private static JSONObject payload(Object... pairs) {
        JSONObject json = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) json.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException invalid) {
            throw new IllegalArgumentException(invalid);
        }
        return json;
    }

    private static Ride ride(JSONObject row) throws JSONException {
        RidePreferences preferences = new RidePreferences(RidePreferences.Window.valueOf(row.getString("window")),
                RidePreferences.Air.valueOf(row.getString("air")),
                RidePreferences.Luggage.valueOf(row.getString("luggage")), row.getString("note"));
        return new Ride(row.getLong("id"), 0, row.getString("ownerId"), row.getString("originId"),
                row.getString("placeId"), row.getLong("departureAt"), row.getLong("latestDepartureAt"),
                row.getString("meetingPoint"), row.getInt("capacity"), row.getInt("confirmed"),
                preferences, false, row.getInt("groupSize"), row.getInt("cancelled") != 0);
    }

    private static Application application(JSONObject row) throws JSONException {
        return new Application(row.getLong("id"), row.getLong("rideId"), row.getString("applicantId"),
                row.getLong("createdAt"), Status.valueOf(row.getString("status")));
    }

    private interface Decode<T> {
        T read(JSONObject value) throws JSONException;
    }
}
