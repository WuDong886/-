package cn.wtc.dianfei;

import org.json.JSONObject;

/** Immutable description of one electricity-meter room. */
final class DormChoice {
    static final String DEFAULT_AREA_ID = "106";
    static final String DEFAULT_AREA_NAME = "武职大光谷东（葛店）校区";
    static final String DEFAULT_BUILD_ID = "75";
    static final String DEFAULT_BUILD_NAME = "光谷东2号公寓";
    static final String DEFAULT_FLOOR_ID = "318";
    static final String DEFAULT_FLOOR_NAME = "照明5层";
    static final String DEFAULT_ROOM_ID = "528";
    static final String DEFAULT_ROOM_NAME = "528房间";

    final String areaId;
    final String areaName;
    final String buildId;
    final String buildName;
    final String floorId;
    final String floorName;
    final String roomId;
    final String roomName;

    DormChoice(String areaId, String areaName, String buildId, String buildName,
               String floorId, String floorName, String roomId, String roomName) {
        this.areaId = safe(areaId);
        this.areaName = safe(areaName);
        this.buildId = safe(buildId);
        this.buildName = safe(buildName);
        this.floorId = safe(floorId);
        this.floorName = safe(floorName);
        this.roomId = safe(roomId);
        this.roomName = safe(roomName);
    }

    static DormChoice defaultChoice() {
        return new DormChoice(DEFAULT_AREA_ID, DEFAULT_AREA_NAME, DEFAULT_BUILD_ID, DEFAULT_BUILD_NAME,
                DEFAULT_FLOOR_ID, DEFAULT_FLOOR_NAME, DEFAULT_ROOM_ID, DEFAULT_ROOM_NAME);
    }

    String key() {
        return areaId + "_" + buildId + "_" + floorId + "_" + roomId;
    }

    String locationLine() {
        return areaName + " · " + buildName + " · " + floorName + " · " + roomName;
    }

    String widgetTitle() {
        String room = roomName.endsWith("房间") ? roomName : roomName + " 房间";
        return room + " · " + floorName;
    }

    String displayName() {
        return buildName + " · " + floorName + " · " + roomName;
    }

    JSONObject toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("areaId", areaId); o.put("areaName", areaName);
            o.put("buildId", buildId); o.put("buildName", buildName);
            o.put("floorId", floorId); o.put("floorName", floorName);
            o.put("roomId", roomId); o.put("roomName", roomName);
            return o;
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    static DormChoice fromJson(JSONObject o) {
        if (o == null) return defaultChoice();
        return new DormChoice(o.optString("areaId", DEFAULT_AREA_ID), o.optString("areaName", DEFAULT_AREA_NAME),
                o.optString("buildId", DEFAULT_BUILD_ID), o.optString("buildName", DEFAULT_BUILD_NAME),
                o.optString("floorId", DEFAULT_FLOOR_ID), o.optString("floorName", DEFAULT_FLOOR_NAME),
                o.optString("roomId", DEFAULT_ROOM_ID), o.optString("roomName", DEFAULT_ROOM_NAME));
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
