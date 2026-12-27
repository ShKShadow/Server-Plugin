package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Monde plat "testworld" : créé avec /testworld, réinitialisé chaque jour à 00h00.
 * Le reset supprime le dossier du monde puis le recrée à la prochaine visite.
 */
public final class TestWorldManager implements CommandExecutor {

    private static final String WORLD_NAME = "testworld";

    private final JavaPlugin plugin;
    private final File dataFile;
    private final YamlConfiguration data;
    private BukkitTask checkTask;

    public TestWorldManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.dataFile = new File(plugin.getDataFolder(), "testworld.yml");
        this.data = YamlConfiguration.loadConfiguration(dataFile);
    }

    /** Lance la vérification du reset quotidien (une fois par minute). */
    public void start() {
        checkTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkDailyReset, 200L, 1200L);
    }

    public void stop() {
        if (checkTask != null) checkTask.cancel();
    }

    private void checkDailyReset() {
        String today = LocalDate.now(ZoneId.systemDefault()).toString();
        if (today.equals(data.getString("last-reset"))) return;

        resetWorld();
        data.set("last-reset", today);
        saveData();
        plugin.getLogger().info("Monde " + WORLD_NAME + " réinitialisé pour le " + today + ".");
    }

    private void resetWorld() {
        World world = Bukkit.getWorld(WORLD_NAME);
        if (world != null) {
            World main = Bukkit.getWorlds().get(0);
            for (Player p : world.getPlayers()) {
                p.teleport(main.getSpawnLocation());
                p.sendMessage("§eLe monde test a été réinitialisé.");
            }
            Bukkit.unloadWorld(world, false);
        }
        try {
            deleteRecursively(new File(Bukkit.getWorldContainer(), WORLD_NAME));
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de supprimer le monde " + WORLD_NAME + " : " + e.getMessage());
        }
    }

    private World getOrCreate() {
        World world = Bukkit.getWorld(WORLD_NAME);
        if (world != null) return world;
        WorldCreator creator = new WorldCreator(WORLD_NAME)
                .environment(World.Environment.NORMAL)
                .type(WorldType.FLAT);
        return Bukkit.createWorld(creator);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("reset")) {
            if (!p.isOp()) {
                p.sendMessage("§cRéservé aux ops.");
                return true;
            }
            resetWorld();
            data.set("last-reset", java.time.LocalDate.now(java.time.ZoneId.systemDefault()).toString());
            saveData();
            p.sendMessage("§aMonde test réinitialisé. Il sera recréé à ta prochaine visite de /testworld.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            p.sendMessage("§aTu es revenu dans le monde principal.");
            return true;
        }

        World world = getOrCreate();
        p.teleport(world.getSpawnLocation());
        p.sendMessage("§aBienvenue dans le monde test (reset chaque jour à 00h00). §7/testworld leave §apour revenir.");
        return true;
    }

    private static void deleteRecursively(File dir) throws IOException {
        if (!dir.exists()) return;
        try (Stream<Path> paths = Files.walk(dir.toPath())) {
            paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder testworld.yml : " + e.getMessage());
        }
    }
}
