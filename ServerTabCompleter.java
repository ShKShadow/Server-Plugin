package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Autocomplétion (touche Tab) pour les commandes de ServerPlugin. */
public final class ServerTabCompleter implements TabCompleter {

    private static final List<String> ANNOUNCE_COLORS =
            List.of("rouge", "bleu", "vert", "jaune", "orange", "violet", "blanc", "cyan");
    private static final List<String> EVENT_COLORS =
            List.of("rouge", "bleu", "vert", "rose", "violet", "blanc", "jaune");
    private static final List<String> DURATIONS = List.of("30s", "5m", "1h", "1d", "1mois");
    private static final List<String> WARP_ACTIONS = List.of("list", "set", "del");
    private static final int MAX_ITEMS = 50;

    private final WarpManager warps;
    private final VilleManager villes;

    public ServerTabCompleter(WarpManager warps, VilleManager villes) {
        this.warps = warps;
        this.villes = villes;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        int n = args.length;
        String current = n == 0 ? "" : args[n - 1];

        switch (name) {
            case "pw" -> {
                if (n == 1) return filter(current, concat(WARP_ACTIONS, warps.names()));
                if (n == 2 && args[0].equalsIgnoreCase("del")) return filter(current, warps.names());
            }
            case "announce" -> {
                if (n == 1) return filter(current, ANNOUNCE_COLORS);
            }
            case "compte" -> {
                if (n == 1) return filter(current, List.of("3", "5", "10"));
            }
            case "restart" -> {
                if (n == 1) return filter(current, List.of("10", "30", "60"));
            }
            case "event" -> {
                if (n == 2) return filter(current, EVENT_COLORS);
                if (n == 3) return filter(current, DURATIONS);
            }
            case "givenuke", "refairenuke" -> {
                if (n == 1) return filter(current, onlineNames());
            }
            case "restore" -> {
                if (n == 1) return filter(current, List.of("nuke"));
            }
            case "testworld" -> {
                if (n == 1) return filter(current, List.of("leave"));
            }
            case "recherche" -> {
                if (n == 1) return filter(current, itemNames());
            }
            case "ville" -> {
                List<String> subs = List.of("create", "spawn", "ban", "unban", "claim", "unclaim", "message",
                        "viewclaim", "delete", "setspawnpoint", "list", "info", "rename");
                if (n == 1) return filter(current, subs);
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (n == 2 && (sub.equals("ban") || sub.equals("unban"))) return filter(current, onlineNames());
                if (n == 2 && sub.equals("claim")) return filter(current, List.of("auto"));
                if (n == 2 && sub.equals("delete")) return filter(current, List.of("confirm"));
                if (n == 2 && sub.equals("spawn")) return filter(current, villes.villeNames());
            }
            case "rp" -> {
                if (n == 1) return filter(current, List.of("panel", "reset"));
            }
            case "nom" -> {
                if (n == 1) return filter(current, List.of("reset"));
            }
            case "langue" -> {
                if (n == 1) return filter(current, List.of("fr", "en", "pl", "de"));
            }
            case "givespecial" -> {
                if (n == 1) return filter(current, List.of("ITEM", "PACK"));
                if (n == 2 && args[0].equalsIgnoreCase("PACK")) return filter(current, List.of("exaltesbox", "exalte"));
                if (n == 2) return filter(current, List.of("pioche_archange", "patate_nucleaire", "bombe_nucleaire",
                        "bague_invisibilite", "hache_archange", "poudre_os_infinie", "caisse_exaltee", "cle_exaltee",
                        "outil_epee_exaltee", "outil_pioche_exaltee", "outil_hache_exaltee", "outil_pelle_exaltee",
                        "outil_houe_exaltee", "casque_exalte", "plastron_exalte", "jambieres_exaltees", "bottes_exaltees", "catalyseur"));
                if (n == 3) return filter(current, concat(onlineNames(), List.of("@a", "@p", "@r", "@s")));
            }
            case "premiumgive" -> {
                if (n == 1) return filter(current, onlineNames());
                if (n == 2) return filter(current, List.of("premium", "premium+"));
            }
            case "journalmaj" -> {
                if (n == 1) return filter(current, List.of("add"));
            }
            case "sugg" -> {
                if (n == 1) return filter(current, List.of("list"));
            }
            case "tvmod" -> {
            }
            case "tvcheck" -> {
                if (n == 1) return filter(current, onlineNames());
                if (n == 2) return filter(current, List.of("reset"));
            }
            case "dreamok" -> {
                if (n == 1) return filter(current, List.of("reset"));
                if (n == 2) return filter(current, onlineNames());
            }
            case "adminhouse" -> {
                if (n == 1) return filter(current, List.of("leave", "setspawn"));
            }
            case "givepatate" -> {
                if (n == 1) return filter(current, onlineNames());
            }
            case "rubis" -> {
                if (n == 1) return filter(current, List.of("acheter", "shop"));
            }
            case "couriel" -> {
                if (n == 1) return filter(current, List.of("envoyer", "boite"));
                if (n == 2 && args[0].equalsIgnoreCase("envoyer")) return filter(current, onlineNames());
            }
            case "wiki" -> {
            }
            case "pub", "modpub" -> {
                if (n == 1) return filter(current, List.of("rouge", "bleu", "vert", "jaune", "orange", "violet", "blanc", "cyan", "rainbow"));
            }
            case "glow" -> {
                if (n == 1) return filter(current, List.of("rainbow", "off", "yellow", "red", "blue", "green", "aqua", "gold", "light_purple", "white", "gray", "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "dark_gray"));
            }
            case "metiers" -> {
                if (n == 1) return filter(current, List.of("panel", "reset"));
            }
            case "premiumtime", "lootboxexaltee", "bugs" -> {
                if (n == 1) return filter(current, onlineNames());
            }
            case "bugreport" -> {
                if (n == 1) return filter(current, List.of("<description>"));
            }
            case "marchantmenu", "spawnmarchant", "marchantdespawn", "marchantcompletepasse", "explodenow", "gel", "mute", "eventprogram" -> {
                if (n == 1) return filter(current, onlineNames());
            }
            case "achetercleexaltee", "compteur", "boutique", "pubdelete", "villeadminadd", "delpremium", "completepremium", "ec", "craft", "ecreset", "help", "rule", "atm" -> {
            }
            case "adminpanel", "clanadmin" -> {
            }
            case "bloque", "tpahere", "tpahereaccept" -> {
                if (n == 1) return filter(current, onlineNames());
            }
            case "pvpzone" -> {
                if (n == 1) return filter(current, List.of("add", "remove", "list"));
            }
            default -> {
            }
        }
        return List.of();
    }

    private static List<String> filter(String prefix, Collection<String> options) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p))
                .limit(MAX_ITEMS)
                .collect(Collectors.toList());
    }

    private static List<String> concat(List<String> a, Collection<String> b) {
        List<String> result = new ArrayList<>(a);
        result.addAll(b);
        return result;
    }

    private static List<String> onlineNames() {
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .collect(Collectors.toList());
    }

    /** Noms d'items en minuscules avec des underscores (ex : diamond_sword), comme pour /recherche. */
    private static List<String> itemNames() {
        return Arrays.stream(Material.values())
                .filter(Material::isItem)
                .map(m -> m.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.toList());
    }

    private static List<String> givespecialIds() {
        List<String> ids = new java.util.ArrayList<>(List.of("pioche_archange", "patate_nucleaire", "bombe_nucleaire",
                "bague_invisibilite", "hache_exaltee"));
        ids.addAll(ExaltedManager.ALL_IDS);
        return ids;
    }
}
