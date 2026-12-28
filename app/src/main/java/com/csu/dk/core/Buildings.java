package com.csu.dk.core;

import java.util.Random;

import org.json.JSONArray;
import org.json.JSONObject;

/** 楼栋坐标查询、球面三点交会定位与随机偏移（对应 Python buildings.py）。 */
public final class Buildings {
    public static final double DEFAULT_BASE_LON = 112.936833;
    public static final double DEFAULT_BASE_LAT = 28.157238;

    private static final double R = 6371000.0;
    private static final double DEG_LAT_M = R * Math.PI / 180.0;
    private static final double PROBE_RADIUS_M = 3000.0;
    private static final double PROBE_RADIUS_RATIO = 0.05;
    private static final double[] PROBE_BEARINGS = {0.0, 120.0, 240.0};
    private static final int LOCATE_ATTEMPTS = 3;
    private static final double VERIFY_MAX_M = 50.0;
    private static final double DEFAULT_FW_MI = 300.0;

    private final JSONObject seed;
    private String lastLocatedName = "";

    public Buildings(String seedJson) {
        JSONObject parsed = null;
        if (seedJson != null && !seedJson.trim().isEmpty()) {
            parsed = Json.parseObject(seedJson);
        }
        this.seed = parsed == null ? new JSONObject() : parsed;
    }

    /** {lon, lat} */
    public double[] base() {
        double[] configured = coord(seed.opt("base"));
        if (configured != null) {
            return configured;
        }
        return new double[]{DEFAULT_BASE_LON, DEFAULT_BASE_LAT};
    }

    /** {lon, lat} 或 null */
    public double[] resolve(String schoolName) {
        String name = schoolName == null ? "" : schoolName.trim();
        if (name.isEmpty()) {
            return null;
        }
        JSONObject points = seed.optJSONObject("points");
        if (points == null) {
            return null;
        }
        return coord(points.opt(name));
    }

    /** 球面距离（米）。 */
    public static double distance(double[] a, double[] b) {
        double lat1 = Math.toRadians(a[1]);
        double lat2 = Math.toRadians(b[1]);
        double sinLat = Math.sin((lat2 - lat1) / 2);
        double sinLon = Math.sin(Math.toRadians(b[0] - a[0]) / 2);
        double h = sinLat * sinLat + Math.cos(lat1) * Math.cos(lat2) * sinLon * sinLon;
        return 2 * R * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    public static double[] shift(double[] point, double east, double north) {
        double degLonM = DEG_LAT_M * Math.cos(Math.toRadians(point[1]));
        return new double[]{point[0] + east / degLonM, point[1] + north / DEG_LAT_M};
    }

    /** 在圆盘内按面积均匀随机取点。 */
    public static double[] scatter(double[] point, double radiusMeters, Random rng) {
        if (radiusMeters <= 0) {
            return point;
        }
        Random random = rng == null ? new Random() : rng;
        double distanceM = radiusMeters * Math.sqrt(random.nextDouble());
        double bearing = random.nextDouble() * 2 * Math.PI;
        return shift(point, distanceM * Math.sin(bearing), distanceM * Math.cos(bearing));
    }

    /** 三点测距交会；返回 {lon, lat}。radius 默认 3000。 */
    public double[] locate(ZhxgApi api, double[] start, double radius, String dklb)
            throws CheckinException {
        double[] basePoint = new double[]{start[0], start[1]};
        double current = radius;
        for (int attempt = 0; attempt < LOCATE_ATTEMPTS; attempt++) {
            double[][] points = new double[PROBE_BEARINGS.length][];
            double[] dists = new double[PROBE_BEARINGS.length];
            for (int i = 0; i < PROBE_BEARINGS.length; i++) {
                double angle = Math.toRadians(PROBE_BEARINGS[i]);
                double[] point = shift(basePoint, current * Math.sin(angle), current * Math.cos(angle));
                JSONObject checked = check(api, point, dklb);
                Double pcMi = Json.toDouble(checked.opt("pcMi"));
                dists[i] = pcMi == null ? 0.0 : pcMi.doubleValue();
                points[i] = point;
            }
            double[] guess = solve(points, dists);
            JSONObject verified = check(api, guess, dklb);
            Double measured = Json.toDouble(verified.opt("pcMi"));
            if (measured != null && measured.doubleValue() <= VERIFY_MAX_M) {
                lastLocatedName = Json.str(verified.opt("yxMc"));
                return guess;
            }
            basePoint = guess;
            double smallest = dists[0];
            for (int i = 1; i < dists.length; i++) {
                smallest = Math.min(smallest, dists[i]);
            }
            current = Math.max(PROBE_RADIUS_M, PROBE_RADIUS_RATIO * smallest);
        }
        throw new CheckinException("未能测定打卡位置，请稍后重试");
    }

    /** forStudent 的返回结果。 */
    public static final class Located {
        public final double[] coord;
        public final String name;
        public final JSONObject verdict;
        public final String source;

        public Located(double[] coord, String name, JSONObject verdict, String source) {
            this.coord = coord;
            this.name = name == null ? "" : name;
            this.verdict = verdict;
            this.source = source == null ? "" : source;
        }
    }

    /** 返回经学校验证的坐标、地点名称、判定结果和来源。 */
    public Located forStudent(ZhxgApi api, String name, String dklb) throws CheckinException {
        String schoolName = name == null ? "" : name.trim();
        boolean hasName = !schoolName.isEmpty();
        if (hasName) {
            double[] cached = resolve(schoolName);
            if (cached != null) {
                JSONObject found = verdict(api, cached, dklb);
                if (Json.truthy(found.opt("canDk"))) {
                    return new Located(cached, schoolName, found, "cache");
                }
            }
        }

        JSONObject probe = verdict(api, base(), dklb);
        if (!hasName) {
            schoolName = Json.str(probe.opt("yxMc"));
        }
        if (Json.truthy(probe.opt("canDk")) && !hasNonNull(probe, "pcMi")) {
            return new Located(base(), schoolName, probe, "base_accepted");
        }
        if (!hasName) {
            double[] cached = resolve(schoolName);
            if (cached != null) {
                JSONObject found = verdict(api, cached, dklb);
                if (Json.truthy(found.opt("canDk"))) {
                    return new Located(cached, schoolName, found, "cache");
                }
            }
        }
        double[] coord = locate(api, base(), PROBE_RADIUS_M, dklb);
        String measured = lastLocatedName == null ? "" : lastLocatedName;
        String finalName = measured.isEmpty() ? schoolName : measured;
        return new Located(coord, finalName, check(api, coord, dklb), "located");
    }

    private static boolean hasNonNull(JSONObject object, String key) {
        return object.has(key) && !object.isNull(key);
    }

    static JSONObject verdict(ZhxgApi api, double[] point, String dklb) throws CheckinException {
        JSONObject body;
        try {
            body = api.checkLocation(point[0], point[1], dklb);
        } catch (java.io.IOException e) {
            throw new CheckinException("定位请求失败：" + e.getMessage(), e);
        }
        if (body == null) {
            body = new JSONObject();
        }
        JSONObject data = "200".equals(Json.str(body.opt("code"))) ? body.optJSONObject("data") : null;
        if (data == null) {
            throw new CheckinException("学校接口没有返回定位判定，请稍后重试");
        }
        if (!data.has("fwMi")) {
            Json.put(data, "fwMi", DEFAULT_FW_MI);
        }
        return data;
    }

    static JSONObject check(ZhxgApi api, double[] point, String dklb) throws CheckinException {
        JSONObject data = verdict(api, point, dklb);
        if (!hasNonNull(data, "pcMi")) {
            throw new CheckinException("学校接口没有返回定位距离，请稍后重试");
        }
        return data;
    }

    private static double[] solve(double[][] points, double[] dists) {
        double[][] p = new double[points.length][];
        for (int i = 0; i < points.length; i++) {
            p[i] = ecef(points[i]);
        }
        double[] chord = new double[dists.length];
        for (int i = 0; i < dists.length; i++) {
            chord[i] = 2 * R * Math.sin(dists[i] / (2 * R));
        }

        double[][] normal = new double[2][3];
        double[] rhs = new double[2];
        for (int i = 1; i <= 2; i++) {
            for (int k = 0; k < 3; k++) {
                normal[i - 1][k] = 2 * (p[i][k] - p[0][k]);
            }
            double si = 0;
            double s0 = 0;
            for (int k = 0; k < 3; k++) {
                si += p[i][k] * p[i][k];
                s0 += p[0][k] * p[0][k];
            }
            rhs[i - 1] = si - s0 + chord[0] * chord[0] - chord[i] * chord[i];
        }

        double[] n1 = normal[0];
        double[] n2 = normal[1];
        double n1n2 = dot(n1, n2);
        double k1 = rhs[0];
        double k2 = rhs[1];
        double sum1 = dot(n1, n1);
        double sum2 = dot(n2, n2);
        double det = sum1 * sum2 - n1n2 * n1n2;
        if (det <= 1e-6 * sum1 * sum2) {
            throw new CheckinException("三个探点重合，无法测定坐标");
        }
        double[] along = new double[]{
                n1[1] * n2[2] - n1[2] * n2[1],
                n1[2] * n2[0] - n1[0] * n2[2],
                n1[0] * n2[1] - n1[1] * n2[0],
        };
        double a = (k1 * sum2 - k2 * n1n2) / det;
        double b = (k2 * sum1 - k1 * n1n2) / det;
        double[] anchor = new double[3];
        for (int k = 0; k < 3; k++) {
            anchor[k] = a * n1[k] + b * n2[k];
        }

        double qa = dot(along, along);
        double qb = 2 * dot(anchor, along);
        double qc = dot(anchor, anchor) - R * R;
        double disc = qb * qb - 4 * qa * qc;
        double[] roots;
        if (disc <= 0) {
            roots = new double[]{-qb / (2 * qa)};
        } else {
            double root = Math.sqrt(disc);
            roots = new double[]{(-qb + root) / (2 * qa), (-qb - root) / (2 * qa)};
        }

        double[] best = null;
        double bestError = Double.POSITIVE_INFINITY;
        for (double t : roots) {
            double[] candidate = geo(new double[]{
                    anchor[0] + t * along[0],
                    anchor[1] + t * along[1],
                    anchor[2] + t * along[2],
            });
            double error = 0;
            for (int i = 0; i < points.length; i++) {
                error = Math.max(error, Math.abs(distance(candidate, points[i]) - dists[i]));
            }
            if (best == null || error < bestError) {
                best = candidate;
                bestError = error;
            }
        }
        if (best == null) {
            throw new CheckinException("三个探点重合，无法测定坐标");
        }
        return best;
    }

    private static double[] ecef(double[] point) {
        double lat = Math.toRadians(point[1]);
        double lon = Math.toRadians(point[0]);
        return new double[]{
                R * Math.cos(lat) * Math.cos(lon),
                R * Math.cos(lat) * Math.sin(lon),
                R * Math.sin(lat),
        };
    }

    private static double[] geo(double[] vector) {
        double x = vector[0];
        double y = vector[1];
        double z = vector[2];
        return new double[]{
                Math.toDegrees(Math.atan2(y, x)),
                Math.toDegrees(Math.atan2(z, Math.hypot(x, y))),
        };
    }

    private static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    private static double[] coord(Object value) {
        if (!(value instanceof JSONArray)) {
            return null;
        }
        JSONArray array = (JSONArray) value;
        if (array.length() != 2) {
            return null;
        }
        try {
            Double first = Json.toDouble(array.opt(0));
            Double second = Json.toDouble(array.opt(1));
            if (first == null || second == null) {
                return null;
            }
            return new double[]{first.doubleValue(), second.doubleValue()};
        } catch (RuntimeException e) {
            return null;
        }
    }
}
