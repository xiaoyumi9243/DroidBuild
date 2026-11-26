package com.xiaoyumi.droidbuild.ai;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import org.json.JSONObject;

/** get_current_time: side-effect free clock read. */
public final class AiTimeTool implements AiTool {

    @Override
    public String name() {
        return "get_current_time";
    }

    @Override
    public String description() {
        return "Get the current date and time. Optionally pass an IANA timezone such as Asia/Shanghai.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "timezone", AiJson.obj("type", "string",
                                "description", "IANA 时区名，例如 Asia/Shanghai、UTC")
                )
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String tz = arguments.optString("timezone", "");
        TimeZone zone = TimeZone.getDefault();
        if (!tz.isEmpty()) {
            TimeZone parsed = TimeZone.getTimeZone(tz);
            if ("GMT".equals(parsed.getID()) && !tz.equalsIgnoreCase("GMT") && !tz.equalsIgnoreCase("UTC")) {
                return AiToolResult.error("未知时区：" + tz);
            }
            zone = parsed;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss (EEEE)", Locale.getDefault());
        fmt.setTimeZone(zone);
        return AiToolResult.ok("当前时间（" + zone.getID() + "）：" + fmt.format(new Date()));
    }
}
