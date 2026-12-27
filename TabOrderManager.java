package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.grade.Grade;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Trie le tab par grade et gère le nametag (préfixe / suffixe au-dessus de la tête).
 *
 * Chaque joueur est dans une équipe propre à lui, nommée gNN_xxxxxxxx :
 *   - gNN : rang dans l'ordre du tab (Minecraft trie par nom d'équipe)
 *   - xxxxxxxx : 8 premiers caractères de son UUID (pour qu'un seul joueur par équipe)
 * Le préfixe et le suffixe de l'équipe sont ceux du nametag (rôle, nom RP, pseudo entre parenthèses).
 */
public final class TabOrderManager implements Listener {

    private static final String OTHER = "g99";
    private static final String TEAM_PATTERN = "g\\d\\d_[0-9a-f]{8}";

    private final JavaPlugin plugin;
    private final BasePlugin base;
    private final List<String> order = new ArrayList<>();
    private final Map<UUID, String[]> nametags = new HashMap<>();

    public TabOrderManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.base = (BasePlugin) plugin.getServer().getPluginManager().getPlugin("BasePlugin");
        loadOrder();
    }

    private void loadOrder() {
        List<String> configured = plugin.getConfig().getStringList("tab-order");
        if (!configured.isEmpty()) {
            order.addAll(configured);
            plugin.getLogger().info("Ordre du tab (config.yml) : " + String.join(" > ", order));
            return;
        }
        File file = new File(plugin.getDataFolder().getParentFile(), "BasePlugin/grades.yml");
        if (!file.exists()) {
            plugin.getLogger().warning("Aucun ordre de tab défini : tri du tab désactivé.");
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("grades");
        if (section == null) return;
        List<String> names = new ArrayList<>(section.getKeys(false));
        names.sort((a, b) -> Integer.compare(
                section.getInt(b + ".priorite", 0),
                section.getInt(a + ".priorite", 0)));
        order.addAll(names);
    }

    private static String gradeTeam(int index) {
        return String.format(Locale.ROOT, "g%02d", index);
    }

    private int indexOf(Player player) {
        if (base == null) return -1;
        Grade grade = base.getGradeManager().gradeOf(player);
        if (grade == null) return -1;
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).equalsIgnoreCase(grade.name())) return i;
        }
        return -1;
    }

    /** Place le joueur dans son équipe avec le préfixe et le suffixe donnés. */
    public void place(Player player, String prefix, String suffix) {
        nametags.put(player.getUniqueId(), new String[]{prefix, suffix});
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        String name = player.getName();

        for (Team t : sb.getTeams()) {
            if (t.getName().matches(TEAM_PATTERN) && t.hasEntry(name)) t.removeEntry(name);
        }

        int index = indexOf(player);
        String teamName = (index < 0 ? OTHER : gradeTeam(index))
                + "_" + player.getUniqueId().toString().substring(0, 8);
        Team team = sb.getTeam(teamName);
        if (team == null) team = sb.registerNewTeam(teamName);
        team.setPrefix(prefix);
        team.setSuffix(suffix);
        team.addEntry(name);
    }

    /** Remet le joueur dans la bonne équipe avec le dernier nametag connu. */
    public void apply(Player player) {
        String[] tag = nametags.getOrDefault(player.getUniqueId(), new String[]{"", ""});
        place(player, tag[0], tag[1]);
    }

    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::apply);
    }

    public void startRefreshTask() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshAll, 600L, 600L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> apply(player), 10L);
    }
}
