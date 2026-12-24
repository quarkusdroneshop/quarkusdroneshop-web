package io.quarkusdroneshop.web.configurator;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 組み合わせの条件。条件はカタログが持ち、画面は結果を表示するだけにする。
 * 書き方は 2 つ。
 * <ul>
 * <li>{@code FRAME.size=M|L}: 選んだ FRAME の size が M か L</li>
 * <li>{@code sum(CAMERA,SENSOR).weight<=MOTOR.payload}: 合計が上限以内</li>
 * <li>{@code has(CAMERA)}: CAMERA を選んでいる</li>
 * </ul>
 * 条件が指す区分をまだ選んでいないときは、違反にしない (必須の区分は別に検査する)。
 */
final class Rules {

    private static final Pattern EQUALS = Pattern.compile("(\\w+)\\.(\\w+)=(.+)");
    private static final Pattern SUM = Pattern.compile("sum\\(([\\w,]+)\\)\\.(\\w+)<=(\\w+)\\.(\\w+)");
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("CAMERA", "カメラ"),
            Map.entry("FRAME", "フレーム"),
            Map.entry("PROP", "プロペラ"),
            Map.entry("MOTOR", "モーター"),
            Map.entry("BASE", "製品"),
            Map.entry("item", "型番"),
            Map.entry("size", "サイズ"),
            Map.entry("power", "出力"),
            Map.entry("voltage", "電圧"),
            Map.entry("weight", "重さ"),
            Map.entry("payload", "積載上限"));

    private static final Pattern HAS = Pattern.compile("has\\((\\w+)\\)");

    private Rules() {
    }

    /** part の条件が、選んだ部品 (part 自身を含む) で満たされない場合は理由を返す。 */
    static String violation(Part part, List<Part> selected) {
        for (String rule : part.requires()) {
            Matcher sum = SUM.matcher(rule);
            if (sum.matches()) {
                List<String> categories = Arrays.asList(sum.group(1).split(","));
                Part limit = byCategory(selected, sum.group(3));
                if (limit == null) {
                    continue;
                }
                long total = selected.stream().filter(p -> categories.contains(p.category()))
                        .mapToLong(p -> number(p, sum.group(2))).sum();
                if (total > number(limit, sum.group(4))) {
                    return label(sum.group(2)) + "の合計 " + total + " が、" + limit.name() + " の"
                            + label(sum.group(4)) + " " + number(limit, sum.group(4)) + " を超えます";
                }
                continue;
            }
            Matcher has = HAS.matcher(rule);
            if (has.matches()) {
                if (byCategory(selected, has.group(1)) == null) {
                    return label(has.group(1)) + "を選ぶと使えます";
                }
                continue;
            }
            Matcher equals = EQUALS.matcher(rule);
            if (!equals.matches()) {
                return "条件を解釈できません: " + rule;
            }
            Part other = byCategory(selected, equals.group(1));
            List<String> allowed = Arrays.asList(equals.group(3).split("\\|"));
            if (other != null && !allowed.contains(other.attributes().get(equals.group(2)))) {
                if ("BASE".equals(equals.group(1)) && "item".equals(equals.group(2))) {
                    return "この製品には付けられません (対応: " + String.join("、", allowed).replace('_', '-') + ")";
                }
                return label(equals.group(1)) + "の" + label(equals.group(2)) + "が "
                        + String.join(" か ", allowed) + " のときに使えます";
            }
        }
        return null;
    }

    private static Part byCategory(List<Part> parts, String category) {
        return parts.stream().filter(p -> p.category().equals(category)).findFirst().orElse(null);
    }

    private static long number(Part part, String attribute) {
        try {
            return Long.parseLong(part.attributes().getOrDefault(attribute, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String label(String key) {
        return LABELS.getOrDefault(key, key);
    }
}
