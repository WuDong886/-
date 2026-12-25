package cn.wtc.dianfei;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Client for the school's H5 electricity-recharge site. The same public guest session works for
 * querying any campus/building/floor/room. No account or payment credentials are involved.
 */
final class PowerApi {
    private static final String BASE = "https://epay.wtc.edu.cn";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String FACTORY = "E022";
    private static final String PROJECT_ID = "11";
    private static final String AC_FACTORY = "E037";
    private static final String AC_PROJECT_ID = "12";

    static final class Option {
        final String id;
        final String name;
        Option(String id, String name) { this.id = id; this.name = name; }
    }

    static final class Result {
        final double remain;
        final double used;
        Result(double remain, double used) { this.remain = remain; this.used = used; }
    }

    static final class AcResult {
        final double kwh;
        final double yuan;
        AcResult(double kwh, double yuan) { this.kwh = kwh; this.yuan = yuan; }
    }

    private PowerApi() {}

    static List<Option> queryAreas() throws Exception {
        return options(request("queryAreaList", "payProjectId=" + enc(PROJECT_ID) + "&factorycode=" + enc(FACTORY)), "areaList");
    }

    static List<Option> queryBuilds(String areaId) throws Exception {
        return options(request("queryBuildList", "areaid=" + enc(areaId) + "&factorycode=" + enc(FACTORY)), "buildList");
    }

    static List<Option> queryFloors(String areaId, String buildId) throws Exception {
        return options(request("queryFloorList", "areaid=" + enc(areaId) + "&buildid=" + enc(buildId) + "&factorycode=" + enc(FACTORY)), "floorList");
    }

    static List<Option> queryRooms(String areaId, String buildId, String floorId) throws Exception {
        String body = "areaid=" + enc(areaId) + "&buildid=" + enc(buildId) + "&floorid=" + enc(floorId) + "&factorycode=" + enc(FACTORY);
        return options(request("queryRoomList", body), "roomList");
    }

    static Result fetch(DormChoice choice) throws Exception {
        String body = "areaid=" + enc(choice.areaId) + "&buildid=" + enc(choice.buildId) + "&floorid=" + enc(choice.floorId)
                + "&roomid=" + enc(choice.roomId) + "&factorycode=" + enc(FACTORY);
        JSONObject o = request("queryRoomElec", body);
        String od = o.optString("oddelec", "").trim();
        String us = o.optString("useelec", "").trim();
        if (od.length() == 0) throw new IOException("该房间暂无电量数据");
        double remain = parseDouble(od);
        double used = parseDouble(us);
        if (Double.isNaN(remain)) throw new IOException("该房间暂无电量数据");
        if (Double.isNaN(used)) used = 0.0d;
        return new Result(remain, used);
    }

    // ------------------------------------------------------------------
    // Air-conditioning electricity project (E037 / project 12)
    // ------------------------------------------------------------------

    static List<Option> queryAcBuilds() throws Exception {
        String body = "factorycode=" + enc(AC_FACTORY) + "&payProjectId=" + enc(AC_PROJECT_ID);
        return objectOptions(request("queryCsdzBuildList", body), "buildList", "builddm", "buildname", true);
    }

    static List<Option> queryAcFloors(String buildId) throws Exception {
        String body = "buildid=" + enc(buildId) + "&factorycode=" + enc(AC_FACTORY) + "&payProjectId=" + enc(AC_PROJECT_ID);
        return objectOptions(request("queryCsdzFloorList", body), "floorList", "floordm", "floorname", false);
    }

    static List<Option> queryAcRooms(String buildId, String floorId) throws Exception {
        String body = "buildid=" + enc(buildId) + "&floorid=" + enc(floorId) + "&factorycode=" + enc(AC_FACTORY) + "&payProjectId=" + enc(AC_PROJECT_ID);
        return objectOptions(request("queryCsdzRoomList", body), "roomList", "roomdm", "roomname", false);
    }

    static List<Option> queryAcMeters(String roomId) throws Exception {
        String body = "roomid=" + enc(roomId) + "&factorycode=" + enc(AC_FACTORY) + "&payProjectId=" + enc(AC_PROJECT_ID);
        return objectOptions(request("queryCsdzMdtypeList", body), "mdTypeList", "mdtype", "mdname", false);
    }

    static AcResult fetchAc(AcChoice choice) throws Exception {
        String body = "mdtype=" + enc(choice.mdtype) + "&roomid=" + enc(choice.roomId)
                + "&factorycode=" + enc(AC_FACTORY) + "&payProjectId=" + enc(AC_PROJECT_ID);
        JSONObject o;
        try {
            o = request("queryCsdzRoomElec", body);
        } catch (IOException e) {
            String msg = e.getMessage();
            if (msg != null && (msg.contains("获取表") || msg.contains("剩余电"))) {
                throw new IOException("该房间暂无空调电量数据", e);
            }
            throw e;
        }
        JSONArray list = o.optJSONArray("sylList");
        if (list == null || list.length() == 0) throw new IOException("该房间暂无空调电量数据");
        JSONObject s = list.optJSONObject(0);
        if (s == null) throw new IOException("该房间暂无空调电量数据");
        double syl = parseDouble(s.optString("SYL", ""));
        double sybz = parseDouble(s.optString("SYBZ", ""));
        double sylje = parseDouble(s.optString("SYLJE", ""));
        double sybzje = parseDouble(s.optString("SYBZJE", ""));
        if (Double.isNaN(syl)) throw new IOException("该房间暂无空调电量数据");
        if (Double.isNaN(sybz)) sybz = 0.0d;
        if (Double.isNaN(sylje)) sylje = 0.0d;
        if (Double.isNaN(sybzje)) sybzje = 0.0d;
        return new AcResult(syl + sybz, sylje + sybzje);
    }

    private static double parseDouble(String s) {
        try { return Double.parseDouble(s.trim()); } catch (Throwable t) { return Double.NaN; }
    }

    static String friendlyError(Throwable e) {
        String msg = e == null ? null : e.getMessage();
        if (msg == null || msg.trim().length() == 0) return "网络异常，请稍后重试";
        String low = msg.toLowerCase(java.util.Locale.ROOT);
        if (msg.length() > 80 || low.contains("failed to connect") || low.contains("timed out") || low.contains("timeout")
                || low.contains("unknownhost") || low.contains("unable to resolve") || low.contains("connection reset")) {
            return "网络连接失败，请检查网络后重试";
        }
        return msg;
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }

    private static List<Option> options(JSONObject obj, String key) {
        ArrayList<Option> list = new ArrayList<Option>();
        JSONArray arr = obj.optJSONArray(key);
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            String raw = arr.optString(i, "");
            int at = raw.indexOf('@');
            if (at > 0) list.add(new Option(raw.substring(0, at).trim(), raw.substring(at + 1).trim()));
            else if (raw.length() > 0) list.add(new Option(raw.trim(), raw.trim()));
        }
        return list;
    }

    private static List<Option> objectOptions(JSONObject obj, String key, String idKey, String nameKey, boolean skipMaster) {
        ArrayList<Option> list = new ArrayList<Option>();
        JSONArray arr = obj.optJSONArray(key);
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString(idKey, "").trim();
            String name = o.optString(nameKey, "").trim();
            if (id.length() == 0) continue;
            if (skipMaster && "公寓总表".equals(name)) continue;
            list.add(new Option(id, name.length() > 0 ? name : id));
        }
        return list;
    }

    /** The campus server is occasionally slow or drops a connection, so each logical query gets a few clean retries. */
    private static JSONObject request(String path, String body) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            HttpURLConnection conn = null;
            try {
                String cookie = openSession();
                conn = (HttpURLConnection) new URL(BASE + "/" + path).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(6500);
                conn.setReadTimeout(11000);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01");
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
                conn.setRequestProperty("Referer", BASE + "/elecdetails5111E022.html");
                if (cookie != null) conn.setRequestProperty("Cookie", cookie);
                OutputStream out = conn.getOutputStream();
                out.write(body.getBytes(UTF8));
                out.flush();
                out.close();
                int code = conn.getResponseCode();
                InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String raw = readAll(in);
                if (code >= 400) throw new IOException("查询失败：" + code);
                if (raw.trim().length() == 0) throw new IOException("接口返回空内容");
                JSONObject obj = new JSONObject(raw);
                if (!"SUCCESS".equals(obj.optString("returncode", ""))) {
                    String msg = obj.optString("returnmsg", "");
                    if (msg.trim().length() == 0) msg = "查询失败";
                    throw new IOException(msg);
                }
                return obj;
            } catch (Exception e) {
                last = e;
                if (attempt < 3) {
                    try { Thread.sleep(550L); } catch (InterruptedException ignored) {}
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        if (last != null) throw last;
        throw new IOException("网络异常");
    }

    private static String openSession() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(BASE + "/openPortal4Youke").openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(6500);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml");
        try {
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            drain(in);
            if (code >= 400) throw new IOException("打开页面失败：" + code);
            String cookie = null;
            for (Map.Entry<String, List<String>> entry : conn.getHeaderFields().entrySet()) {
                String key = entry.getKey();
                if (key == null || !"Set-Cookie".equalsIgnoreCase(key)) continue;
                List<String> values = entry.getValue();
                if (values == null) continue;
                for (int i = 0; i < values.size(); i++) {
                    String first = values.get(i).split(";", 2)[0].trim();
                    if (first.toUpperCase().startsWith("JSESSIONID=")) cookie = first;
                }
            }
            return cookie;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), UTF8);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private static void drain(InputStream in) {
        if (in == null) return;
        try {
            byte[] buf = new byte[4096];
            while (in.read(buf) > 0) {}
        } catch (Throwable ignored) {
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
