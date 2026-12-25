package cn.wtc.dianfei;

import org.json.JSONObject;

/** One air-conditioning meter selected independently from the lighting room. */
final class AcChoice {
    final String buildId, buildName, floorId, floorName, roomId, roomName, mdtype, mdName;

    AcChoice(String buildId, String buildName, String floorId, String floorName,
             String roomId, String roomName, String mdtype, String mdName) {
        this.buildId = safe(buildId);
        this.buildName = safe(buildName);
        this.floorId = safe(floorId);
        this.floorName = safe(floorName);
        this.roomId = safe(roomId);
        this.roomName = safe(roomName);
        this.mdtype = safe(mdtype);
        this.mdName = safe(mdName);
    }

    String key() {
        return buildId + "_" + floorId + "_" + roomId + "_" + mdtype;
    }

    String locationLine() {
        return buildName + " · " + floorName + " · " + roomName + (mdName.length() > 0 ? " · " + mdName : "");
    }

    String displayName() {
        return roomName;
    }

    JSONObject toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("buildId", buildId); o.put("buildName", buildName);
            o.put("floorId", floorId); o.put("floorName", floorName);
            o.put("roomId", roomId); o.put("roomName", roomName);
            o.put("mdtype", mdtype); o.put("mdName", mdName);
            return o;
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    static AcChoice fromJson(JSONObject o) {
        if (o == null) return null;
        String roomId = o.optString("roomId", "");
        String mdtype = o.optString("mdtype", "");
        if (roomId.length() == 0 || mdtype.length() == 0) return null;
        return new AcChoice(o.optString("buildId", ""), o.optString("buildName", ""),
                o.optString("floorId", ""), o.optString("floorName", ""),
                roomId, o.optString("roomName", ""), mdtype, o.optString("mdName", ""));
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
