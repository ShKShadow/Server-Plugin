package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bombe nucléaire : une seule dans le serveur, utilisable une fois par jour et par joueur.
 *
 * Commandes :
 *   /givenuke <pseudo>   donne la bombe (refusé si elle existe déjà)
 *   /nukereprendre       retire la bombe à tous les joueurs connectés et te la donne
 *
 * Activation : clic droit avec la bombe en main sur un bloc.
 *   - un faisceau rouge (balise) part du bloc visé vers le ciel
 *   - des TNT sont posées par paquets, puis un compte à rebours s'affiche pour tout le monde
 *   - toutes les TNT explosent au même tick, à la fin du compte à rebours
 */
public final class NukeManager implements Listener, CommandExecutor {

    /** Fuse très longue : les TNT n'explosent pas seules, c'est le plugin qui déclenche l'explosion. */
    private static final int SAFETY_FUSE = 10_000_000;
    private static final float EXPLOSION_POWER = 4.0f;

    private final JavaPlugin plugin;
    private final NamespacedKey key;
    private final File file;
    private final YamlConfiguration data;
    private ActiveBomb active;

    /** État d'une bombe en cours. */
    private static final class ActiveBomb {
        final List<TNTPrimed> tnts = new ArrayList<>();
        final Map<Location, BlockData> beam = new LinkedHashMap<>();
        final BossBar bar;
        long explodeAt;
        final int totalTicks;
        BukkitTask spawner;
        BukkitTask timer;

        ActiveBomb(BossBar bar, long explodeAt, int totalTicks) {
            this.bar = bar;
            this.explodeAt = explodeAt;
            this.totalTicks = totalTicks;
        }
    }

    public NukeManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "nuke");
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "nuke.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    // ---------- Commandes ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.givenuke")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("nukereprendre")) {
            reprendre(sender);
            return true;
        }

        // /restore nuke  (même effet que /nukereprendre)
        if (cmd.getName().equalsIgnoreCase("restore")) {
            if (args.length != 1 || !args[0].equalsIgnoreCase("nuke")) {
                sender.sendMessage("§cUsage : /restore nuke");
                return true;
            }
            reprendre(sender);
            return true;
        }

        // /refairenuke <pseudo> : efface la limite journalière pour que le joueur puisse la refaire
        if (cmd.getName().equalsIgnoreCase("refairenuke")) {
            if (args.length != 1) {
                sender.sendMessage("§cUsage : /refairenuke <pseudo>");
                return true;
            }
            UUID id = Bukkit.getOfflinePlayer(args[0]).getUniqueId();
            data.set("last-use." + id, null);
            saveData();
            sender.sendMessage("§aLa bombe peut à nouveau être utilisée aujourd'hui par " + args[0] + ".");
            Player online = Bukkit.getPlayer(id);
            if (online != null) online.sendMessage("§aTu peux à nouveau utiliser la bombe aujourd'hui.");
            return true;
        }

        // /explodenow : fait exploser la bombe en cours immédiatement
        if (cmd.getName().equalsIgnoreCase("explodenow")) {
            if (active == null) {
                sender.sendMessage("§cAucune bombe n'est en cours.");
                return true;
            }
            active.explodeAt = Bukkit.getCurrentTick();
            sender.sendMessage("§cExplosion immédiate.");
            return true;
        }

        // /givenuke <pseudo>
        if (args.length != 1) {
            sender.sendMessage("§cUsage : /givenuke <pseudo>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
            return true;
        }
        if (wandExists()) {
            sender.sendMessage("§cUne bombe nucléaire existe déjà sur le serveur. Utilise /nukereprendre pour la récupérer.");
            return true;
        }

        target.getInventory().addItem(createWand());
        data.set("holder", target.getUniqueId().toString());
        saveData();

        sender.sendMessage("§aBombe nucléaire donnée à " + target.getName() + ".");
        target.sendMessage("§cTu as reçu la BOMBE NUCLÉAIRE.");
        return true;
    }

    /** Retire la bombe à tous les joueurs connectés, réinitialise le détenteur et la donne à l'expéditeur. */
    private void reprendre(CommandSender sender) {
        int removed = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            int n = removeWands(p.getInventory());
            removed += n;
            if (n > 0) p.sendMessage("§cLa bombe nucléaire t'a été reprise par un admin.");
        }

        data.set("holder", null);
        saveData();

        if (sender instanceof Player me) {
            me.getInventory().addItem(createWand());
            me.sendMessage("§aBombe nucléaire reprise (" + removed + " retirée(s)) et donnée à toi.");
        } else {
            sender.sendMessage("§aBombe nucléaire reprise (" + removed + " retirée(s)).");
        }
    }

    /** Vrai si une bombe est dans un inventaire en ligne, ou si son détenteur est hors ligne. */
    private boolean wandExists() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (containsWand(p.getInventory())) return true;
        }
        String holder = data.getString("holder", "");
        if (holder.isEmpty()) return false;
        try {
            UUID id = UUID.fromString(holder);
            return Bukkit.getPlayer(id) == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean containsWand(Inventory inv) {
        for (ItemStack item : inv.getContents()) {
            if (isWand(item)) return true;
        }
        return false;
    }

    /** Supprime toutes les bombes d'un inventaire et renvoie leur nombre. */
    private int removeWands(Inventory inv) {
        int count = 0;
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isWand(contents[i])) {
                inv.setItem(i, null);
                count++;
            }
        }
        return count;
    }

    // ---------- Bâton ----------

    public ItemStack createWand() {
        ItemStack item = new ItemStack(Material.STONE_BUTTON);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("BOMBE NUCLÉAIRE", NamedTextColor.DARK_RED, TextDecoration.BOLD));
        meta.lore(java.util.List.of(
                Component.text("Clic droit sur un bloc pour armer", NamedTextColor.GRAY),
                Component.text("Une utilisation par jour", NamedTextColor.DARK_GRAY)));
        meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isWand(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    // ---------- Activation ----------

    @EventHandler
    public void onRightClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != EquipmentSlot.HAND) return;

        Player p = e.getPlayer();
        if (!isWand(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);

        if (active != null) {
            p.sendMessage("§cUne bombe est déjà en cours.");
            return;
        }

        String today = LocalDate.now().toString();
        String lastUseKey = "last-use." + p.getUniqueId();
        if (today.equals(data.getString(lastUseKey))) {
            p.sendMessage("§cTu as déjà utilisé ta bombe aujourd'hui.");
            return;
        }
        data.set(lastUseKey, today);
        saveData();

        int count = plugin.getConfig().getInt("nuke.tnt-count", 200000);
        int batch = plugin.getConfig().getInt("nuke.batch-size", 2000);
        double radius = plugin.getConfig().getDouble("nuke.radius", 10.0);
        int fuseSeconds = plugin.getConfig().getInt("nuke.fuse-seconds", 30);
        int beamHeight = plugin.getConfig().getInt("nuke.beam-height", 200);

        Block target = e.getClickedBlock().getRelative(e.getBlockFace());
        Location base = target.getLocation().add(0.5, 0, 0.5);
        int totalTicks = fuseSeconds * 20;

        BossBar bar = Bukkit.createBossBar(formatTitle(totalTicks), BarColor.RED, BarStyle.SOLID);
        Bukkit.getOnlinePlayers().forEach(bar::addPlayer);

        ActiveBomb bomb = new ActiveBomb(bar, Bukkit.getCurrentTick() + totalTicks, totalTicks);
        active = bomb;

        placeBeam(bomb, target, beamHeight);
        startSpawner(bomb, base, count, batch, radius);
        startTimer(bomb);

        for (Player online : Bukkit.getOnlinePlayers()) {
            online.sendMessage("§c§lBOMBE NUCLÉAIRE ARMÉE par " + p.getName() + " : explosion dans " + fuseSeconds + " secondes !");
        }
    }

    /** Pose une balise rouge (beacon + verre rouge jusqu'au ciel). Les blocs d'origine sont mémorisés. */
    private void placeBeam(ActiveBomb bomb, Block target, int height) {
        World world = target.getWorld();
        int maxY = Math.min(world.getMaxHeight() - 1, target.getY() + height);
        setTracked(bomb, target, Material.BEACON);
        for (int y = target.getY() + 1; y <= maxY; y++) {
            setTracked(bomb, world.getBlockAt(target.getX(), y, target.getZ()), Material.RED_STAINED_GLASS);
        }
    }

    private void setTracked(ActiveBomb bomb, Block block, Material type) {
        bomb.beam.putIfAbsent(block.getLocation(), block.getBlockData());
        block.setType(type, false);
    }

    /** Pose les TNT par paquets, un paquet par tick, pour ne pas figer le serveur. */
    private void startSpawner(ActiveBomb bomb, Location base, int count, int batch, double radius) {
        World world = base.getWorld();
        bomb.spawner = new BukkitRunnable() {
            int spawned = 0;

            @Override
            public void run() {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                int end = Math.min(count, spawned + batch);
                for (; spawned < end; spawned++) {
                    Location loc = base.clone().add(
                            rnd.nextDouble(-radius, radius),
                            rnd.nextDouble(0, radius / 2.0),
                            rnd.nextDouble(-radius, radius));
                    TNTPrimed tnt = world.spawn(loc, TNTPrimed.class, t -> t.setFuseTicks(SAFETY_FUSE));
                    bomb.tnts.add(tnt);
                }
                if (spawned >= count) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Met à jour le compte à rebours pour tout le monde, chaque tick. */
    private void startTimer(ActiveBomb bomb) {
        bomb.timer = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long remaining = bomb.explodeAt - Bukkit.getCurrentTick();
            if (remaining <= 0) {
                explode(bomb);
                return;
            }
            bomb.bar.setTitle(formatTitle(remaining));
            bomb.bar.setProgress(Math.min(1.0, Math.max(0.0, remaining / (double) bomb.totalTicks)));
        }, 0L, 1L);
    }

    /** Toutes les TNT explosent au même tick, puis la balise est retirée. */
    private void explode(ActiveBomb bomb) {
        if (bomb.timer != null) bomb.timer.cancel();
        if (bomb.spawner != null) bomb.spawner.cancel();

        // 1) Relever les positions et retirer les TNT, pour éviter les explosions en chaîne
        List<Location> spots = new ArrayList<>(bomb.tnts.size());
        for (TNTPrimed tnt : bomb.tnts) {
            if (tnt.isValid()) {
                spots.add(tnt.getLocation());
                tnt.remove();
            }
        }
        bomb.tnts.clear();

        // 2) Toutes les explosions au même tick
        for (Location loc : spots) {
            loc.getWorld().createExplosion(loc, EXPLOSION_POWER, false, true);
        }

        // 3) Retirer la balise (restaure les blocs d'origine)
        for (Map.Entry<Location, BlockData> entry : bomb.beam.entrySet()) {
            entry.getKey().getBlock().setBlockData(entry.getValue(), false);
        }
        bomb.beam.clear();

        bomb.bar.removeAll();
        active = null;

        for (Player online : Bukkit.getOnlinePlayers()) {
            online.sendMessage("§c§lBOOM ! La bombe nucléaire a explosé (" + plugin.getConfig().getInt("nuke.tnt-count", 1000) + " TNT posées).");
        }
    }

    private static String formatTitle(long ticks) {
        return "La bombe explose dans " + String.format(Locale.FRANCE, "%.2f", ticks / 20.0);
    }

    // ---------- Connexion ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (active != null) active.bar.addPlayer(p);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            boolean isHolder = p.getUniqueId().toString().equals(data.getString("holder", ""));
            if (containsWand(p.getInventory()) && !isHolder) {
                removeWands(p.getInventory());
                p.sendMessage("§cLa bombe nucléaire ne t'appartient plus et a été retirée.");
            }
            if (isHolder && !containsWand(p.getInventory())) {
                data.set("holder", null);
                saveData();
            }
        }, 40L);
    }

    private void saveData() {
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Impossible de sauvegarder nuke.yml : " + ex.getMessage());
        }
    }
}
