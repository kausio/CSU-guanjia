package com.csu.dk.ecard;

import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 慧新E校（新中新）校园卡接口解析：{@code /berserker-app/ykt/tsm/queryCurrentCard}。
 *
 * <p>接口返回 {@code {"code":200,"success":true,"data":{"card":[{...}]}}}，
 * 金额字段为整数（单位：分），卡号等字段已由服务端掩码。
 */
public final class EcardParser {

    /** 解析后的校园卡信息。 */
    public static final class CardInfo {
        public final boolean ok;
        public final String message;
        /** 主账户余额（分）。 */
        public final long balanceFen;
        /** 电子账户余额（分）。 */
        public final long electronicBalanceFen;
        /** 未结算金额（分）。 */
        public final long unsettledFen;
        public final String account;
        public final String cardName;
        public final String holderName;
        public final String expireDate;
        public final String statusText;

        CardInfo(boolean ok, String message, long balanceFen, long electronicBalanceFen,
                 long unsettledFen, String account, String cardName, String holderName,
                 String expireDate, String statusText) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.balanceFen = balanceFen;
            this.electronicBalanceFen = electronicBalanceFen;
            this.unsettledFen = unsettledFen;
            this.account = account == null ? "" : account;
            this.cardName = cardName == null ? "" : cardName;
            this.holderName = holderName == null ? "" : holderName;
            this.expireDate = expireDate == null ? "" : expireDate;
            this.statusText = statusText == null ? "" : statusText;
        }

        /** 余额格式化为两位小数的元字符串，例如 "12.34"。 */
        public String balanceYuan() {
            return formatFen(balanceFen);
        }

        public String electronicBalanceYuan() {
            return formatFen(electronicBalanceFen);
        }

        public String unsettledYuan() {
            return formatFen(unsettledFen);
        }
    }

    private static final Pattern TOKEN_PATTERN =
            Pattern.compile("synjones-auth=([A-Za-z0-9_\\.\\-]+)");

    private EcardParser() {
    }

    /** 从「整条网址」或「裸 JWT」里提取 synjones-auth 令牌；失败返回 ""。 */
    public static String extractToken(String input) {
        if (input == null) {
            return "";
        }
        String text = input.trim();
        if (text.isEmpty()) {
            return "";
        }
        Matcher matcher = TOKEN_PATTERN.matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        // 裸 JWT：三段、以 eyJ 开头
        if (text.startsWith("eyJ") && text.split("\\.").length == 3) {
            return text;
        }
        return "";
    }

    public static CardInfo parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return fail("接口返回为空");
        }
        JSONObject root;
        try {
            root = new JSONObject(json.trim());
        } catch (Exception error) {
            return fail("接口返回不是 JSON（可能令牌已失效）");
        }
        int code = root.optInt("code", -1);
        if (code != 200) {
            String message = root.optString("message", "");
            if (message.isEmpty()) {
                message = root.optString("msg", "");
            }
            return fail(message.isEmpty() ? ("接口返回 code=" + code) : message);
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            return fail("接口未返回卡片数据");
        }
        org.json.JSONArray cards = data.optJSONArray("card");
        if (cards == null || cards.length() == 0) {
            return fail("没有可用的校园卡");
        }
        JSONObject card = cards.optJSONObject(0);
        if (card == null) {
            return fail("卡片数据为空");
        }
        long balance = card.optLong("db_balance", 0L);
        long electronic = card.optLong("elec_accamt", 0L);
        long unsettled = card.optLong("unsettle_amount", 0L);
        String account = card.optString("account", "");
        String cardName = card.optString("card_name", "");
        if (cardName.isEmpty()) {
            cardName = card.optString("card_name_en", "");
        }
        String holder = card.optString("name", "");
        String expire = card.optString("expdate", "");
        return new CardInfo(true, "", balance, electronic, unsettled,
                account, cardName, holder, expire, statusText(card));
    }

    private static String statusText(JSONObject card) {
        StringBuilder builder = new StringBuilder();
        int lost = card.optInt("lostflag", 0);
        builder.append(lost == 1 ? "已挂失" : "正常");
        int freeze = card.optInt("freezeflag", 0);
        if (freeze == 1) {
            builder.append(" · 已冻结");
        }
        int status = card.optInt("acc_status", 0);
        if (status == 0) {
            builder.append(" · 账户正常");
        }
        String type = card.optString("cardtype", "");
        if (!type.isEmpty()) {
            int index = type.indexOf('#');
            builder.append(" · ").append(index >= 0 ? type.substring(index + 1) : type);
        }
        return builder.toString();
    }

    static String formatFen(long fen) {
        long abs = Math.abs(fen);
        String sign = fen < 0 ? "-" : "";
        return sign + (abs / 100) + "." + String.format(java.util.Locale.US, "%02d", abs % 100);
    }

    private static CardInfo fail(String message) {
        return new CardInfo(false, message, 0L, 0L, 0L, "", "", "", "", "");
    }
}