package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.clan.Clan;
import com.example.baseplugin.clan.ClanManager;
import com.example.baseplugin.util.MoneyFormat;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.block.Block;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Villes appartenant à un clan (une ville par clan).
 *
 * /ville create <nom>            chef de clan : crée la ville à ta position
 * /ville spawn [nom]             téléportation au spawn de la ville (sauf si banni)
 * /ville ban|unban <pseudo>      chef de la ville
 * /ville claim                   claim le chunk où tu es (500$ payés à la pose, puis 500$ chaque semaine)
 * /ville claim auto              claim automatique des chunks sur lesquels tu marches (toggle)
 * /ville unclaim                 retire le claim du chunk où tu es
 * /ville message <texte>         message affiché (dans le chat, seulement pour toi) quand on entre dans la ville
 *
 * Protection : dans un chunk claimé, seuls les membres du clan propriétaire peuvent casser ou poser des blocs.
 * Limite : 300 chunks par clan. L'argent vient de la banque du clan.
 */
public final class VilleManager implements CommandExecutor, Listener {

    private static final double CLAIM_PRICE = 250.0;
    private static final int MAX_CLAIMS_PER_CLAN = 500;
    private static final long WEEKLY_CHECK_TICKS = 20L * 60 * 10;

    /** Une ville appartient à un clan. claims : chunk -> semaine du dernier paiement. */
    private static final class Ville {
        final String clanKey;
        String name;
        UUID owner;
        Location spawn;
        String message;
        final Set<UUID> banned = new HashSet<>();
        boolean admin;
        int bonusClaims;
        final Set<UUID> members = new HashSet<>();
        final Map<UUID, String> rankOf = new HashMap<>();
        final Map<String, String> claims = new HashMap<>();

        Ville(String clanKey, String name, UUID owner) {
            this.clanKey = clanKey;
            this.name = name;
            this.owner = owner;
            this.message = "Bienvenue dans " + name + ".";
        }
    }

    private final JavaPlugin plugin;
    private final ClanManager clans;
    private final File file;
    private final YamlConfiguration data;
    private final Map<String, Ville> villes = new LinkedHashMap<>();      // clanKey -> ville
    private final Map<String, String> claimOwner = new HashMap<>();       // chunkKey -> clanKey
    /** Dernier chunk connu de chaque joueur (une téléportation ne déclenche pas de message d'entrée). */
    private final Map<UUID, String> lastChunk = new HashMap<>();
    private final Map<UUID, Long> suppressUntil = new HashMap<>();
    private final Map<UUID, String> pendingInvites = new HashMap<>();
    private final Set<UUID> autoClaim = ConcurrentHashMap.newKeySet();
    private BukkitTask weeklyTask;

    public VilleManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.clans = base.getClanManager();
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "villes.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        load();
    }

    public void start() {
        weeklyTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkWeekly, 200L, WEEKLY_CHECK_TICKS);
    }

    public void stop() {
        if (weeklyTask != null) weeklyTask.cancel();
    }

    // ---------- Outils ----------

    /** Clé d'un clan : son nom en minuscules (clé utilisée par ClanManager). */
    private static String clanKeyOf(Clan clan) {
        return clan.name().toLowerCase(Locale.ROOT);
    }

    private Clan clanOf(Player p) {
        return clans.clanOf(p.getUniqueId());
    }

    private Ville villeOf(Player p) {
        Clan clan = clanOf(p);
        return clan == null ? null : villes.get(clanKeyOf(clan));
    }

    private Ville villeByName(String name) {
        for (Ville v : villes.values()) {
            if (v.name.equalsIgnoreCase(name)) return v;
        }
        return null;
    }

    static String chunkKey(Chunk c) {
        return c.getWorld().getName() + ":" + c.getX() + ":" + c.getZ();
    }

    private static String weekKey() {
        LocalDate d = LocalDate.now(ZoneId.systemDefault());
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private boolean canBuild(Player p, Chunk chunk) {
        String owner = claimOwner.get(chunkKey(chunk));
        if (owner == null) return true;
        Clan mine = clanOf(p);
        if (mine != null && clanKeyOf(mine).equals(owner)) return true;
        Ville v = villes.get(owner);
        return v != null && v.members.contains(p.getUniqueId());
    }

    // ---------- Commande /ville ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof Player ri && args.length > 0 && args[0].equalsIgnoreCase("invite")) {
            Ville v = villeOf(ri);
            if (v == null || !(v.owner.equals(ri.getUniqueId()) || "Second".equals(v.rankOf.get(ri.getUniqueId())))) {
                ri.sendMessage("§cSeul le Maire ou le Second peut inviter dans la ville.");
                return true;
            }
            if (args.length != 2) { ri.sendMessage("§cUsage : /ville invite <pseudo>"); return true; }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { ri.sendMessage("§cJoueur introuvable (connecté requis)."); return true; }
            pendingInvites.put(target.getUniqueId(), v.clanKey);
            ri.sendMessage("§aInvitation envoyée à " + target.getName() + ".");
            target.sendMessage("§e" + ri.getName() + " t'invite dans la ville " + v.name + ". Tape §f/ville accept§e.");
            return true;
        }
        if (sender instanceof Player ra && args.length > 0 && args[0].equalsIgnoreCase("accept")) {
            String key = pendingInvites.remove(ra.getUniqueId());
            Ville v = key == null ? null : villes.get(key);
            if (v == null) { ra.sendMessage("§cAucune invitation en attente."); return true; }
            v.members.add(ra.getUniqueId());
            v.rankOf.putIfAbsent(ra.getUniqueId(), "Habitant");
            save();
            ra.sendMessage("§aTu fais maintenant partie de la ville " + v.name + ".");
            return true;
        }
        if (sender instanceof Player rp1 && args.length > 0 && args[0].equalsIgnoreCase("rankpromote")) {
            Ville v = villeOf(rp1);
            if (v == null || !v.owner.equals(rp1.getUniqueId())) { rp1.sendMessage("§cSeul le Maire peut changer les rangs."); return true; }
            if (args.length != 3 || !List.of("Maire", "Second", "Gradé", "Habitant").contains(args[2])) {
                rp1.sendMessage("§cUsage : /ville rankpromote <joueur> <Maire|Second|Gradé|Habitant>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { rp1.sendMessage("§cJoueur introuvable (connecté requis)."); return true; }
            v.rankOf.put(target.getUniqueId(), args[2]);
            save();
            rp1.sendMessage("§a" + target.getName() + " est maintenant " + args[2] + " de " + v.name + ".");
            target.sendMessage("§aTu es maintenant " + args[2] + " de " + v.name + ".");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("villeadminadd")) {
            if (!(sender instanceof Player ap)) {
                sender.sendMessage("Cette commande est réservée aux joueurs.");
                return true;
            }
            if (args.length < 1) {
                ap.sendMessage("§cUsage : /villeadminadd <nom de la ville>");
                return true;
            }
            Ville target = villeByName(String.join(" ", args));
            if (target == null) {
                ap.sendMessage("§cVille introuvable.");
                return true;
            }
            target.admin = true;
            save();
            ap.sendMessage("§aVille admin : " + target.name + " (claims illimités, pas de mobs hostiles, pas de PvP).");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length == 0) {
            sendHelp(p);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> create(p, args);
            case "spawn" -> spawn(p, args);
            case "ban" -> ban(p, args, true);
            case "unban" -> ban(p, args, false);
            case "claim" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("auto")) toggleAuto(p);
                else claimChunk(p, p.getChunk(), true);
            }
            case "unclaim" -> unclaim(p);
            case "delete" -> delete(p, args);
            case "setspawnpoint" -> setSpawnPoint(p);
            case "list" -> list(p);
            case "info" -> info(p);
            case "rename" -> rename(p, args);
            case "viewclaim" -> viewClaim(p);
            case "message" -> setMessage(p, args);
            default -> sendHelp(p);
        }
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage("§e/ville create <nom> §7- crée ta ville (chef de clan)");
        p.sendMessage("§e/ville spawn [nom] §7- téléportation au spawn");
        p.sendMessage("§e/ville claim §7- claim le chunk où tu es (500$ / semaine)");
        p.sendMessage("§e/ville claim auto §7- claim automatique en marchant");
        p.sendMessage("§e/ville unclaim §7- retire le claim du chunk");
        p.sendMessage("§e/ville ban|unban <pseudo> §7- chef de ville");
        p.sendMessage("§e/ville message <texte> §7- message d'entrée dans la ville");
        p.sendMessage("§e/ville viewclaim §7- affiche le contour bleu de ta ville pendant 20 s");
        p.sendMessage("§e/ville delete confirm §7- supprime ta ville (chef uniquement)");
        p.sendMessage("§e/ville setspawnpoint §7- définit le spawn de ta ville à ta position");
        p.sendMessage("§e/ville list §7- liste des villes");
        p.sendMessage("§e/ville info §7- infos de ta ville");
        p.sendMessage("§e/ville rename <nom> §7- renomme ta ville (chef)");
    }

    private void create(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§cUsage : /ville create <nom>");
            return;
        }
        Clan clan = clanOf(p);
        if (clan == null) {
            p.sendMessage("§cTu dois être dans un clan pour créer une ville.");
            return;
        }
        if (!clan.owner().equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef du clan peut créer la ville.");
            return;
        }
        String key = clanKeyOf(clan);
        if (villes.containsKey(key)) {
            p.sendMessage("§cTon clan a déjà une ville.");
            return;
        }
        String name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        if (villeByName(name) != null) {
            p.sendMessage("§cUne ville porte déjà ce nom.");
            return;
        }

        Ville ville = new Ville(key, name, p.getUniqueId());
        ville.spawn = p.getLocation();
        villes.put(key, ville);
        save();
        p.sendMessage("§aVille §f" + name + " §acréée. Spawn défini à ta position.");
    }

    private void spawn(Player p, String[] args) {
        Ville ville;
        if (args.length >= 2) {
            ville = villeByName(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
        } else {
            ville = villeOf(p);
        }
        if (ville == null) {
            p.sendMessage("§cVille introuvable.");
            return;
        }
        if (ville.banned.contains(p.getUniqueId())) {
            p.sendMessage("§cTu es banni de cette ville.");
            return;
        }
        if (ville.spawn == null || ville.spawn.getWorld() == null) {
            p.sendMessage("§cLe spawn de cette ville n'est pas défini.");
            return;
        }
        p.teleport(ville.spawn);
        p.sendMessage("§aTéléporté à la ville §f" + ville.name + "§a.");
    }

    private void ban(Player p, String[] args, boolean banning) {
        if (args.length < 2) {
            p.sendMessage("§cUsage : /ville " + (banning ? "ban" : "unban") + " <pseudo>");
            return;
        }
        Ville ville = villeOf(p);
        if (ville == null || !ville.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef de la ville peut bannir.");
            return;
        }
        UUID target = Bukkit.getOfflinePlayer(args[1]).getUniqueId();
        if (banning) ville.banned.add(target);
        else ville.banned.remove(target);
        save();
        p.sendMessage((banning ? "§cBanni : " : "§aDébanni : ") + args[1] + ".");
    }

    private void toggleAuto(Player p) {
        if (autoClaim.remove(p.getUniqueId())) {
            p.sendMessage("§7Claim automatique désactivé.");
        } else {
            autoClaim.add(p.getUniqueId());
            p.sendMessage("§aClaim automatique activé : marche sur un chunk pour le claimer (500$ / semaine).");
        }
    }

    /** Claim un chunk pour le clan du joueur. Retourne true si le claim a réussi. */
    private boolean claimChunk(Player p, Chunk chunk, boolean notify) {
        Clan clan = clanOf(p);
        if (clan == null) {
            if (notify) p.sendMessage("§cTu n'es pas dans un clan.");
            return false;
        }
        String key = clanKeyOf(clan);
        Ville ville = villes.get(key);
        if (ville == null) {
            if (notify) p.sendMessage("§cTon clan n'a pas de ville. Crée-en une avec /ville create <nom>.");
            return false;
        }
        String ck = chunkKey(chunk);
        if (claimOwner.containsKey(ck)) {
            if (notify) p.sendMessage("§cCe chunk est déjà claimé.");
            return false;
        }
        if (!ville.admin && ville.claims.size() >= MAX_CLAIMS_PER_CLAN + ville.bonusClaims) {
            if (notify) p.sendMessage("§cLimite atteinte : " + MAX_CLAIMS_PER_CLAN + " chunks maximum par clan.");
            return false;
        }
        if (!clans.withdrawBank(key, CLAIM_PRICE)) {
            if (notify) p.sendMessage("§cLa banque du clan n'a pas assez d'argent (" + MoneyFormat.formatMoney(CLAIM_PRICE) + " requis).");
            return false;
        }

        ville.claims.put(ck, weekKey());
        claimOwner.put(ck, key);
        save();
        if (notify) {
            p.sendMessage("§aChunk claimé pour §e" + MoneyFormat.formatMoney(CLAIM_PRICE)
                    + "§a, puis " + MoneyFormat.formatMoney(CLAIM_PRICE) + " chaque semaine.");
        }
        return true;
    }

    private void unclaim(Player p) {
        Chunk chunk = p.getChunk();
        String ck = chunkKey(chunk);
        String owner = claimOwner.get(ck);
        if (owner == null) {
            p.sendMessage("§cCe chunk n'est pas claimé.");
            return;
        }
        Clan clan = clanOf(p);
        if (clan == null || !clanKeyOf(clan).equals(owner)) {
            p.sendMessage("§cCe chunk n'appartient pas à ton clan.");
            return;
        }
        Ville ville = villes.get(owner);
        if (ville != null) ville.claims.remove(ck);
        claimOwner.remove(ck);
        save();
        p.sendMessage("§eClaim retiré (pas de remboursement).");
    }

    private void setMessage(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§cUsage : /ville message <texte>");
            return;
        }
        Ville ville = villeOf(p);
        if (ville == null || !ville.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef de la ville peut changer le message.");
            return;
        }
        ville.message = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        save();
        p.sendMessage("§aMessage d'entrée mis à jour.");
    }

    private void delete(Player p, String[] args) {
        Ville ville = villeOf(p);
        if (ville == null || !ville.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef de la ville peut la supprimer.");
            return;
        }
        if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
            p.sendMessage("§cTape §e/ville delete confirm §cpour supprimer ta ville. Les claims sont perdus, sans remboursement.");
            return;
        }
        for (String ck : ville.claims.keySet()) claimOwner.remove(ck);
        villes.remove(ville.clanKey);
        save();
        p.sendMessage("§eVille supprimée. Tous ses claims ont été retirés.");
    }

    /** Affiche le contour bleu de la ville (chunks claimés) pendant 20 secondes, autour du joueur. */
    /** Contours actifs : un par joueur. Re-taper /ville viewclaim les désactive. */
    private final Map<UUID, BukkitRunnable> outlines = new HashMap<>();

    private void viewClaim(Player p) {
        BukkitRunnable running = outlines.remove(p.getUniqueId());
        if (running != null) {
            running.cancel();
            p.sendMessage("§7Contours désactivés.");
            return;
        }
        Ville ville = villeOf(p);
        if (ville == null || ville.claims.isEmpty()) {
            p.sendMessage("§cTa ville n'a aucun chunk claimé.");
            return;
        }
        String world = p.getWorld().getName();
        Set<String> chunks = new HashSet<>();
        for (String ck : ville.claims.keySet()) {
            if (ck.startsWith(world + ":")) chunks.add(ck);
        }
        if (chunks.isEmpty()) {
            p.sendMessage("§cAucun chunk de ta ville dans ce monde.");
            return;
        }
        p.sendMessage("§bContours activés. Re-tape /ville viewclaim pour les désactiver.");
        Particle.DustOptions blue = new Particle.DustOptions(Color.fromRGB(0, 120, 255), 2.0f);
        Particle.DustOptions red = new Particle.DustOptions(Color.RED, 2.0f);
        BukkitRunnable task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!p.isOnline()) {
                    cancel();
                    outlines.remove(p.getUniqueId());
                    return;
                }
                drawOutline(p, chunks, blue, red);
            }
        };
        outlines.put(p.getUniqueId(), task);
        task.runTaskTimer(plugin, 0L, 10L);
    }

    /** Bordure bleue autour des chunks claimés ; un carré rouge pour chaque chunk manquant à l'intérieur de la zone. */
    private void drawOutline(Player p, Set<String> chunks, Particle.DustOptions blue, Particle.DustOptions red) {
        World w = p.getWorld();
        double y = p.getLocation().getY() + 2.0;
        int minCx = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE, minCz = Integer.MAX_VALUE, maxCz = Integer.MIN_VALUE;
        for (String ck : chunks) {
            String[] parts = ck.split(":");
            int cx = Integer.parseInt(parts[1]);
            int cz = Integer.parseInt(parts[2]);
            minCx = Math.min(minCx, cx); maxCx = Math.max(maxCx, cx);
            minCz = Math.min(minCz, cz); maxCz = Math.max(maxCz, cz);
            int minX = cx * 16, minZ = cz * 16;
            if (!chunks.contains(w.getName() + ":" + (cx - 1) + ":" + cz)) edge(p, minX, minZ, minX, minZ + 16, y, blue);
            if (!chunks.contains(w.getName() + ":" + (cx + 1) + ":" + cz)) edge(p, minX + 16, minZ, minX + 16, minZ + 16, y, blue);
            if (!chunks.contains(w.getName() + ":" + cx + ":" + (cz - 1))) edge(p, minX, minZ, minX + 16, minZ, y, blue);
            if (!chunks.contains(w.getName() + ":" + cx + ":" + (cz + 1))) edge(p, minX, minZ + 16, minX + 16, minZ + 16, y, blue);
        }
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (chunks.contains(w.getName() + ":" + cx + ":" + cz)) continue;
                int minX = cx * 16, minZ = cz * 16;
                edge(p, minX, minZ, minX + 16, minZ, y, red);
                edge(p, minX + 16, minZ, minX + 16, minZ + 16, y, red);
                edge(p, minX + 16, minZ + 16, minX, minZ + 16, y, red);
                edge(p, minX, minZ + 16, minX, minZ, y, red);
            }
        }
    }

    /** Points espacés de 2 blocs le long d'un segment, visibles jusqu'à 256 blocs. */
    private void edge(Player p, double x1, double z1, double x2, double z2, double y, Particle.DustOptions dust) {
        World w = p.getWorld();
        int steps = 8;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            Location loc = new Location(w, x1 + (x2 - x1) * t, y, z1 + (z2 - z1) * t);
            if (loc.distanceSquared(p.getLocation()) > 256.0 * 256.0) continue;
            p.spawnParticle(Particle.DUST, loc, 2, 0.1, 0.1, 0.1, 0, dust);
        }
    }

    private void setSpawnPoint(Player p) {
        Ville ville = villeOf(p);
        if (ville == null || !ville.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef de la ville peut définir son spawn.");
            return;
        }
        ville.spawn = p.getLocation();
        save();
        p.sendMessage("§aSpawn de la ville défini à ta position.");
    }

    private void list(Player p) {
        if (villes.isEmpty()) {
            p.sendMessage("§7Aucune ville pour le moment.");
            return;
        }
        p.sendMessage("§6§lVilles");
        for (Ville v : villes.values()) {
            Player owner = Bukkit.getPlayer(v.owner);
            String ownerName = owner != null ? owner.getName() : Bukkit.getOfflinePlayer(v.owner).getName();
            p.sendMessage("§e" + v.name + " §7- chef : §f" + ownerName + " §7- chunks : §f" + v.claims.size());
        }
    }

    private void info(Player p) {
        Ville v = villeOf(p);
        if (v == null) {
            p.sendMessage("§cTon clan n'a pas de ville.");
            return;
        }
        Player owner = Bukkit.getPlayer(v.owner);
        String ownerName = owner != null ? owner.getName() : Bukkit.getOfflinePlayer(v.owner).getName();
        p.sendMessage("§6Ville : §f" + v.name);
        p.sendMessage("§7Chef : §f" + ownerName);
        p.sendMessage("§7Chunks claimés : §f" + v.claims.size() + " / " + MAX_CLAIMS_PER_CLAN);
        p.sendMessage("§7Bannis : §f" + v.banned.size());
        p.sendMessage("§7Message d'entrée : §f" + v.message);
        p.sendMessage("§7Spawn : " + (v.spawn == null ? "non défini" : "défini"));
    }

    private void rename(Player p, String[] args) {
        Ville v = villeOf(p);
        if (v == null || !v.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cSeul le chef de la ville peut la renommer.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage("§cUsage : /ville rename <nom>");
            return;
        }
        String name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        Ville other = villeByName(name);
        if (other != null && other != v) {
            p.sendMessage("§cUne ville porte déjà ce nom.");
            return;
        }
        v.name = name;
        save();
        p.sendMessage("§aVille renommée en §f" + name + "§a.");
    }

    /** Nom de la ville du joueur (ou null). Utilisé par le tab. */
    public String villeNameOf(Player p) {
        Ville v = villeOf(p);
        return v == null ? null : v.name;
    }

    /** Vrai si le joueur peut casser ce bloc (chunk libre ou claim de son clan). */
    public boolean canBreak(Player p, Block b) {
        return canBuild(p, b.getChunk());
    }

    /** Rang de ville d'un joueur (Maire, Second, Gradé, Habitant). */
    public String rankOf(UUID id) {
        Clan clan = clans.clanOf(id);
        if (clan == null) return null;
        Ville v = villes.get(clan.name().toLowerCase(Locale.ROOT));
        if (v == null) return null;
        if (v.owner.equals(id)) return "Maire";
        return v.rankOf.getOrDefault(id, "Habitant");
    }

    public void setRankOf(String clanKey, UUID id, String rank) {
        Ville v = villes.get(clanKey);
        if (v == null) return;
        v.rankOf.put(id, rank);
        save();
    }

    public void addBonusClaims(String clanKey, int delta) {
        Ville v = villes.get(clanKey);
        if (v == null) return;
        v.bonusClaims = Math.max(0, v.bonusClaims + delta);
        save();
    }

    public int bonusClaimsOf(String clanKey) {
        Ville v = villes.get(clanKey);
        return v == null ? 0 : v.bonusClaims;
    }

    public boolean hasVille(String clanKey) {
        return villes.containsKey(clanKey);
    }

    /** Noms de toutes les villes (pour l'autocomplétion). */
    public java.util.List<String> villeNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Ville v : villes.values()) names.add(v.name);
        return names;
    }

    /** Pas de tir à l'arc dans les villes admin. */
    @EventHandler
    public void onAdminBow(org.bukkit.event.entity.EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player shooter)) return;
        String owner = claimOwner.get(chunkKey(shooter.getLocation().getChunk()));
        if (owner == null) return;
        Ville v = villes.get(owner);
        if (v != null && v.admin) {
            e.setCancelled(true);
            shooter.sendMessage("§cPas d'arc dans une ville admin.");
        }
    }

    /** Cadres (avec leurs objets) : on ne peut pas les casser dans une ville admin ni dans un chunk claimé non membre. */
    @EventHandler
    public void onFrameBreak(org.bukkit.event.hanging.HangingBreakByEntityEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.ItemFrame)) return;
        if (!(e.getRemover() instanceof Player p)) return;
        if (p.isOp()) return;
        String owner = claimOwner.get(chunkKey(e.getEntity().getLocation().getChunk()));
        if (owner == null) return;
        Ville v = villes.get(owner);
        boolean locked = v != null && v.admin;
        if (locked || !canBuild(p, e.getEntity().getLocation().getChunk())) {
            e.setCancelled(true);
            p.sendMessage("§cTu ne peux pas casser ce cadre ici.");
        }
    }

    /** Pas de PvP dans les chunks d'une ville admin. */
    @EventHandler
    public void onAdminPvp(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !(e.getDamager() instanceof Player)) return;
        String owner = claimOwner.get(chunkKey(victim.getLocation().getChunk()));
        if (owner == null) return;
        Ville v = villes.get(owner);
        if (v != null && v.admin) e.setCancelled(true);
    }

    /** Pas de dégâts de creeper dans les chunks claimés. */
    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (!(e.getEntity() instanceof Creeper)) return;
        if (claimOwner.containsKey(chunkKey(e.getLocation().getChunk()))) e.setCancelled(true);
    }

    /** Pas de mobs hostiles qui apparaissent dans les chunks claimés. */
    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof Monster)) return;
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        if (claimOwner.containsKey(chunkKey(e.getLocation().getChunk()))) e.setCancelled(true);
    }

    // ---------- Protection et entrée dans un chunk ----------

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (canBuild(e.getPlayer(), e.getBlock().getChunk())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage("§cChunk claimé par une ville : seuls les membres du clan peuvent casser ici.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (canBuild(e.getPlayer(), e.getBlock().getChunk())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage("§cChunk claimé par une ville : seuls les membres du clan peuvent poser ici.");
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        lastChunk.put(e.getPlayer().getUniqueId(), chunkKey(e.getTo().getChunk()));
        suppressUntil.put(e.getPlayer().getUniqueId(), System.currentTimeMillis() + 5000L);
    }

    @EventHandler
    public void onJoinChunk(PlayerJoinEvent e) {
        lastChunk.put(e.getPlayer().getUniqueId(), chunkKey(e.getPlayer().getLocation().getChunk()));
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Chunk to = e.getTo().getChunk();
        String toKey = chunkKey(to);
        Player p = e.getPlayer();
        String fromKey = lastChunk.getOrDefault(p.getUniqueId(), chunkKey(e.getFrom().getChunk()));
        if (fromKey.equals(toKey)) return;
        lastChunk.put(p.getUniqueId(), toKey);
        if (System.currentTimeMillis() < suppressUntil.getOrDefault(p.getUniqueId(), 0L)) return;
        if (p.getWorld().getSpawnLocation().distance(p.getLocation()) < 100) return;

        String owner = claimOwner.get(toKey);

        // Message d'entrée : seulement pour ce joueur
        if (owner != null && !owner.equals(claimOwner.get(fromKey))) {
            Ville v = villes.get(owner);
            if (v != null) p.sendMessage("§6[" + v.name + "] §f" + v.message);
        }

        // Claim automatique
        if (owner == null && autoClaim.contains(p.getUniqueId())) {
            if (!claimChunk(p, to, false)) {
                autoClaim.remove(p.getUniqueId());
                p.sendMessage("§cClaim automatique désactivé (impossible de claimer ce chunk).");
            }
        }
    }

    // ---------- Paiement hebdomadaire ----------

    /** Chaque semaine, chaque chunk claimé est facturé à la banque de son clan. */
    private void checkWeekly() {
        String week = weekKey();
        boolean changed = false;
        for (Ville v : villes.values()) {
            for (String ck : new ArrayList<>(v.claims.keySet())) {
                if (week.equals(v.claims.get(ck))) continue;
                if (clans.withdrawBank(v.clanKey, CLAIM_PRICE)) {
                    v.claims.put(ck, week);
                } else {
                    v.claims.remove(ck);
                    claimOwner.remove(ck);
                    notifyOwner(v, "§cUn chunk de ta ville a été retiré : la banque du clan n'a pas payé la semaine.");
                }
                changed = true;
            }
        }
        if (changed) save();
    }

    private void notifyOwner(Ville v, String message) {
        Player owner = Bukkit.getPlayer(v.owner);
        if (owner != null) owner.sendMessage(message);
    }

    // ---------- Sauvegarde ----------

    private void load() {
        ConfigurationSection section = data.getConfigurationSection("villes");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection s = section.getConfigurationSection(key);
            if (s == null) continue;
            UUID owner;
            try {
                owner = UUID.fromString(s.getString("owner", ""));
            } catch (IllegalArgumentException e) {
                continue;
            }
            Ville v = new Ville(key, s.getString("name", key), owner);
            v.message = s.getString("message", v.message);
            v.admin = s.getBoolean("admin", false);
            v.bonusClaims = s.getInt("bonus-claims", 0);
            for (String m : s.getStringList("members")) { try { v.members.add(UUID.fromString(m)); } catch (IllegalArgumentException ignored) { } }
            ConfigurationSection ranks = s.getConfigurationSection("ranks");
            if (ranks != null) for (String k : ranks.getKeys(false)) {
                try { v.rankOf.put(UUID.fromString(k), ranks.getString(k, "Habitant")); } catch (IllegalArgumentException ignored) { }
            }
            World world = Bukkit.getWorld(s.getString("spawn.world", ""));
            if (world != null) {
                v.spawn = new Location(world, s.getDouble("spawn.x"), s.getDouble("spawn.y"), s.getDouble("spawn.z"),
                        (float) s.getDouble("spawn.yaw"), (float) s.getDouble("spawn.pitch"));
            }
            for (String b : s.getStringList("banned")) {
                try {
                    v.banned.add(UUID.fromString(b));
                } catch (IllegalArgumentException ignored) {
                }
            }
            ConfigurationSection claims = s.getConfigurationSection("claims");
            if (claims != null) {
                for (String ck : claims.getKeys(false)) {
                    v.claims.put(ck, claims.getString(ck, ""));
                    claimOwner.put(ck, key);
                }
            }
            villes.put(key, v);
        }
        plugin.getLogger().info("villes.yml chargé : " + villes.size() + " ville(s).");
    }

    private void save() {
        data.set("villes", null);
        for (Ville v : villes.values()) {
            String p = "villes." + v.clanKey;
            data.set(p + ".name", v.name);
            data.set(p + ".owner", v.owner.toString());
            data.set(p + ".message", v.message);
            data.set(p + ".admin", v.admin);
            data.set(p + ".bonus-claims", v.bonusClaims);
            data.set(p + ".members", v.members.stream().map(UUID::toString).toList());
            for (Map.Entry<UUID, String> rk : v.rankOf.entrySet()) data.set(p + ".ranks." + rk.getKey(), rk.getValue());
            if (v.spawn != null && v.spawn.getWorld() != null) {
                data.set(p + ".spawn.world", v.spawn.getWorld().getName());
                data.set(p + ".spawn.x", v.spawn.getX());
                data.set(p + ".spawn.y", v.spawn.getY());
                data.set(p + ".spawn.z", v.spawn.getZ());
                data.set(p + ".spawn.yaw", (double) v.spawn.getYaw());
                data.set(p + ".spawn.pitch", (double) v.spawn.getPitch());
            }
            java.util.List<String> banned = new ArrayList<>();
            for (UUID b : v.banned) banned.add(b.toString());
            data.set(p + ".banned", banned);
            for (Map.Entry<String, String> c : v.claims.entrySet()) {
                data.set(p + ".claims." + c.getKey(), c.getValue());
            }
        }
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder villes.yml : " + e.getMessage());
        }
    }
}
