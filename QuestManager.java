package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Quêtes RP : 20 par métier (facile 1 rubis, moyen 2, difficile 3).
 * Données des quêtes : quests.yml (dans le dossier du plugin, modifiable).
 * Progression : quests.yml de données (progress.<uuid>.<id>, done.<uuid>.<id>) -> fichier quests-progress.yml.
 */
public final class QuestManager implements CommandExecutor, Listener {

    private record Quest(String id, String metier, String niveau, String type, String cible, int quantite, long recompense, String texte) {
    }

    private final JavaPlugin plugin;
    private final RpManager rp;
    private final RubisManager rubis;
    private final PremiumManager premium;
    private final List<Quest> quests = new ArrayList<>();
    private final File progressFile;
    private final YamlConfiguration progress;

    public QuestManager(JavaPlugin plugin, RpManager rp, RubisManager rubis, PremiumManager premium) {
        this.plugin = plugin;
        this.rp = rp;
        this.rubis = rubis;
        this.premium = premium;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        File questFile = new File(plugin.getDataFolder(), "quests.yml");
        if (!questFile.exists()) plugin.saveResource("quests.yml", false);
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(questFile);
        List<?> raw = cfg.getMapList("quests");
        for (Object o : raw) {
            if (!(o instanceof java.util.Map<?, ?> m)) continue;
            quests.add(new Quest(
                    String.valueOf(m.get("id")), String.valueOf(m.get("metier")), String.valueOf(m.get("niveau")),
                    String.valueOf(m.get("type")), String.valueOf(m.get("cible")),
                    Integer.parseInt(String.valueOf(m.get("quantite"))),
                    Long.parseLong(String.valueOf(m.get("recompense"))),
                    String.valueOf(m.get("texte"))));
        }
        this.progressFile = new File(plugin.getDataFolder(), "quests-progress.yml");
        this.progress = YamlConfiguration.loadConfiguration(progressFile);
        plugin.getLogger().info("Quêtes chargées : " + quests.size());
    }

    /** Premium+ et Omega : récompense x2 ; premium : x1,5 ; sinon x1. */
    private double bonusOf(Player p) {
        String tier = premium.tierOf(p.getUniqueId());
        if (tier == null) return 1.0;
        return tier.equals("premium+") ? 2.0 : 1.5;
    }

    private void save() {
        try {
            progress.save(progressFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder quests-progress.yml : " + e.getMessage());
        }
    }

    /** Avance les quêtes du métier du joueur qui correspondent à cette action. */
    private void advance(Player p, String type, String cible, int amount) {
        String metier = rp.roleOf(p.getUniqueId());
        if (metier == null) return;
        for (Quest q : quests) {
            if (!q.metier().equals(metier) || !q.type().equals(type) || !q.cible().equals(cible)) continue;
            String base = "progress." + p.getUniqueId() + "." + q.id();
            if (progress.getBoolean("done." + p.getUniqueId() + "." + q.id(), false)) continue;
            int now = Math.min(q.quantite(), progress.getInt(base, 0) + amount);
            progress.set(base, now);
            if (now >= q.quantite()) {
                progress.set("done." + p.getUniqueId() + "." + q.id(), true);
                long gain = Math.round(q.recompense() * bonusOf(p));
                rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) + gain);
                rubis.refresh(p);
                p.sendMessage(Component.text("Quête terminée : " + q.texte() + " (+" + gain + " rubis)", NamedTextColor.GREEN));
            }
        }
        save();
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        advance(e.getPlayer(), "break", e.getBlock().getType().name(), 1);
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        if (e.getEntity().getKiller() == null) return;
        String cible = e.getEntity() instanceof Player ? "PLAYER" : e.getEntityType().name();
        advance(e.getEntity().getKiller(), "kill", cible, 1);
    }

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getRecipe() == null) return;
        Material result = e.getRecipe().getResult().getType();
        advance(p, "craft", result.name(), Math.max(1, e.getRecipe().getResult().getAmount()));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        String metier = rp.roleOf(p.getUniqueId());
        if (metier == null) {
            p.sendMessage("§cChoisis d'abord ton métier avec /rp panel.");
            return true;
        }
        p.sendMessage(Component.text("Quêtes : " + metier, NamedTextColor.GOLD, TextDecoration.BOLD));
        for (Quest q : quests) {
            if (!q.metier().equals(metier)) continue;
            boolean done = progress.getBoolean("done." + p.getUniqueId() + "." + q.id(), false);
            int now = progress.getInt("progress." + p.getUniqueId() + "." + q.id(), 0);
            String status = done ? "§a✔" : "§7" + now + "/" + q.quantite();
            p.sendMessage("§e[" + q.niveau() + " • " + q.recompense() + " rubis] §f" + q.texte() + " " + status);
        }
        return true;
    }
}
