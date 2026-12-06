package com.argutus.faith.hook;

import com.argutus.faith.model.Religion;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * MC Bridge faith-event posts (§F19). The bridge tails the server
 * log; the plugin emits ONE structured log line per faith event and
 * the bridge renders/posts it. Format (pipe-delimited, stable -
 * mirrors ArgutusCompanies' CompanyEvents):
 *
 *   FAITH_EVENT|type=<type>|faith=<name>|actor=<playerName or ->|detail=<free text, no pipes>
 *
 * Types: founded. This class is the ONLY emitter - keep the format
 * stable.
 */
public final class FaithEvents {

    private FaithEvents() {
    }

    public static void emit(JavaPlugin plugin, String type, Religion faith, String actorName, String detail) {
        plugin.getLogger().info(line(type, faith, actorName, detail));
    }

    /**
     * The one structured line. Package-private (unlike the mirror
     * classes, which build the string inside emit) so the stable
     * format itself is unit-tested; emit() logs exactly this string.
     */
    static String line(String type, Religion faith, String actorName, String detail) {
        String safeDetail = detail == null ? "" : detail.replace("|", "/").replace("\n", " ");
        return "FAITH_EVENT|type=" + type
                + "|faith=" + (faith == null ? "-" : faith.name())
                + "|actor=" + (actorName == null ? "-" : actorName)
                + "|detail=" + safeDetail;
    }

    public static void founded(JavaPlugin plugin, Religion faith, String founderName) {
        emit(plugin, "founded", faith, founderName, foundedDetail(faith, founderName));
    }

    /** The founding announcement text (package-private for tests). */
    static String foundedDetail(Religion faith, String founderName) {
        StringBuilder sb = new StringBuilder("A new faith is founded: ");
        sb.append(faith == null ? "-" : faith.name());
        if (faith != null && faith.tenets() != null && !faith.tenets().isEmpty()) {
            sb.append(" (").append(String.join(", ", faith.tenets())).append(")");
        }
        if (founderName != null) sb.append(" by ").append(founderName);
        return sb.toString();
    }
}
