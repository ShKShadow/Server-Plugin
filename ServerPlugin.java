package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import org.bukkit.Bukkit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class ServerPlugin extends JavaPlugin {

    private WarpManager warps;
    private TabOrderManager tab;
    private EventCommand event;
    private NukeManager nuke;
    private CountdownCommand countdown;
    private TestWorldManager testWorld;
    private ChestShopManager chestShops;
    private VilleManager villes;
    private MilitaryPotatoManager potato;
    private RubisManager rubis;
    private PremiumManager premium;
    private JournalManager journal;
    private RpManager rp;
    private WikiManager wiki;
    private SuggestionCommand suggestions;
    private SpecialItemManager special;
    private LangManager lang;
    private AdminHouseManager adminHouse;
    private BoutiqueManager boutique;
    private SocialManager social;
    private QuestManager quests;
    private PvpZoneManager pvpZones;
    private HeadManager heads;
    private GlowManager glow;
    private CompteurManager compteur;
    private SharinganManager sharingan;
    private PubManager pubs;
    private CleExalteeShop cleShop;
    private AdminPanelManager adminPanel;
    private DestructeurManager destructeur;
    private HelpManager help;
    private ExtraItemsManager extra;
    private MerchantManager merchant;
    private CourielManager couriel;
    private ShopSearchCommand shopSearch;
    private TvModPromptManager tvMod;
    private ModPromptManager mods;
    private ExaltedManager exalted;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (getServer().getPluginManager().getPlugin("BasePlugin") == null) {
            getLogger().severe("BasePlugin introuvable : désactivation de ServerPlugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        BasePlugin base = (BasePlugin) getServer().getPluginManager().getPlugin("BasePlugin");

        warps = new WarpManager(this);
        tab = new TabOrderManager(this);
        event = new EventCommand(this);
        nuke = new NukeManager(this);
        countdown = new CountdownCommand(this);
        testWorld = new TestWorldManager(this);
        chestShops = new ChestShopManager(this, base);
        villes = new VilleManager(this, base);
        suggestions = new SuggestionCommand(this);
        lang = new LangManager(this);
        potato = new MilitaryPotatoManager(this);
        rubis = new RubisManager(this, base);
        premium = new PremiumManager(this, base);
        extra = new ExtraItemsManager(this, villes, premium);
        couriel = new CourielManager(this);
        special = new SpecialItemManager(this, villes, nuke, extra);
        exalted = new ExaltedManager(this, rubis);
        exalted.setItems(extra, special);
        special.setExalted(exalted);
        merchant = new MerchantManager(this, rubis, extra, special, villes, exalted);
        journal = new JournalManager(this);
        rp = new RpManager(this, base, tab);
        quests = new QuestManager(this, rp, rubis, premium);
        pvpZones = new PvpZoneManager(this);
        pubs = new PubManager(this, premium);
        cleShop = new CleExalteeShop(rubis, exalted);
        adminPanel = new AdminPanelManager(this);
        destructeur = new DestructeurManager(this);
        heads = new HeadManager(this, destructeur);
        glow = new GlowManager(this, premium, tab);
        compteur = new CompteurManager(this);
        sharingan = new SharinganManager(this);
        special.setHeads(heads);
        special.setSharingan(sharingan);
        special.setDestructeur(destructeur);
        help = new HelpManager(lang);
        rp.setVilles(villes);
        rp.setPremium(premium);
        wiki = new WikiManager(this, base);
        tvMod = new TvModPromptManager(this);
        mods = new ModPromptManager(this);

        getCommand("pw").setExecutor(new WarpCommand(warps));
        getCommand("announce").setExecutor(new AnnounceCommand());
        getCommand("compte").setExecutor(countdown);
        getCommand("restart").setExecutor(new RestartCommand(this, countdown));
        getCommand("event").setExecutor(event);
        getCommand("nukereprendre").setExecutor(nuke);
        getCommand("restore").setExecutor(nuke);
        getCommand("refairenuke").setExecutor(nuke);
        getCommand("testworld").setExecutor(testWorld);
        shopSearch = new ShopSearchCommand(this, chestShops, lang);
        getCommand("recherche").setExecutor(shopSearch);
        getCommand("langue").setExecutor(lang);
        getCommand("ville").setExecutor(villes);
        getCommand("villeadminadd").setExecutor(villes);
        getCommand("rubis").setExecutor(rubis);
        getCommand("premiumgive").setExecutor(premium);
        getCommand("journalmaj").setExecutor(journal);
        getCommand("rp").setExecutor(rp);
        getCommand("nom").setExecutor(rp);
        getCommand("wiki").setExecutor(wiki);
        getCommand("sugg").setExecutor(suggestions);
        getCommand("givespecial").setExecutor(special);
        getCommand("ec").setExecutor(extra);
        getCommand("craft").setExecutor(extra);
        getCommand("ecreset").setExecutor(extra);
        getCommand("spawnmarchant").setExecutor(merchant);
        getCommand("couriel").setExecutor(couriel);
        getCommand("tvmod").setExecutor(tvMod);
        getCommand("tvcheck").setExecutor(tvMod);
        getCommand("dreamok").setExecutor(mods);
        adminHouse = new AdminHouseManager(this);
        boutique = new BoutiqueManager(this, rubis, premium);
        social = new SocialManager(this, base);
        getCommand("adminhouse").setExecutor(adminHouse);
        getCommand("explodenow").setExecutor(nuke);
        getCommand("metiers").setExecutor(quests);
        getCommand("marchantmenu").setExecutor(merchant);
        MenuManager menu = new MenuManager(this);
        getCommand("menu").setExecutor(menu);
        getServer().getPluginManager().registerEvents(menu, this);
        EventWorldManager evWorld = new EventWorldManager(this);
        getCommand("event").setExecutor((sender, cmd, label, args) -> args.length == 3 ? event.onCommand(sender, cmd, label, args) : evWorld.onCommand(sender, cmd, label, args));
        getServer().getPluginManager().registerEvents(evWorld, this);
        getCommand("tetes").setExecutor(heads.tetesExecutor());
        getCommand("glow").setExecutor(glow);
        getCommand("compteur").setExecutor(compteur);
        getCommand("lootboxexaltee").setExecutor((sender, cmd, label, args) -> {
            if (!sender.hasPermission("serverplugin.lootboxexaltee")) { sender.sendMessage("§cTu n'as pas la permission."); return true; }
            Player target = args.length == 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player sp0 ? sp0 : null);
            if (target == null) { sender.sendMessage("§cUsage : /lootboxexaltee [pseudo]"); return true; }
            target.getInventory().addItem(exalted.create(ExaltedManager.CRATE_ID));
            sender.sendMessage("§aLootbox exaltée donnée à " + target.getName() + ".");
            return true;
        });
        BugReportManager bugs = new BugReportManager(this, base);
        getCommand("bugreport").setExecutor(bugs);
        getCommand("bugs").setExecutor(bugs);
        getServer().getPluginManager().registerEvents(bugs, this);
        getCommand("pub").setExecutor(pubs);
        getCommand("pubdelete").setExecutor(pubs);
        getCommand("modpub").setExecutor(pubs);
        getCommand("achetercleexaltee").setExecutor(cleShop);
        getCommand("adminpanel").setExecutor(adminPanel);
        getCommand("pvpzone").setExecutor(pvpZones);
        getCommand("help").setExecutor(help);
        getCommand("rule").setExecutor(new RuleCommand(this));
        getCommand("boutique").setExecutor(boutique);
        getCommand("delpremium").setExecutor(premium);
        getCommand("premiumtime").setExecutor(premium);
        getCommand("completepremium").setExecutor(premium);
        for (String c : List.of("gel", "mute", "bloque", "tpahere", "tpahereaccept", "atm", "eventprogram")) {
            getCommand(c).setExecutor(social);
        }
        getCommand("marchantdespawn").setExecutor(merchant);
        getCommand("marchantcompletepasse").setExecutor(merchant);

        // Autocomplétion (touche Tab) pour toutes les commandes du plugin
        ServerTabCompleter completer = new ServerTabCompleter(warps, villes);
        // Tab sur TOUTES les commandes du plugin (lues dans plugin.yml)
        for (String name : getDescription().getCommands().keySet()) {
            org.bukkit.command.PluginCommand pc = getCommand(name);
            if (pc != null) pc.setTabCompleter(completer);
        }

        getServer().getPluginManager().registerEvents(tab, this);
        getServer().getPluginManager().registerEvents(event, this);
        getServer().getPluginManager().registerEvents(nuke, this);
        getServer().getPluginManager().registerEvents(chestShops, this);
        getServer().getPluginManager().registerEvents(villes, this);
        getServer().getPluginManager().registerEvents(potato, this);
        getServer().getPluginManager().registerEvents(rubis, this);
        getServer().getPluginManager().registerEvents(premium, this);
        getServer().getPluginManager().registerEvents(rp, this);
        getServer().getPluginManager().registerEvents(wiki, this);
        getServer().getPluginManager().registerEvents(special, this);
        getServer().getPluginManager().registerEvents(extra, this);
        getServer().getPluginManager().registerEvents(merchant, this);
        getServer().getPluginManager().registerEvents(exalted, this);
        getServer().getPluginManager().registerEvents(new ClanAdminManager(base, villes), this);
        getServer().getPluginManager().registerEvents(couriel, this);
        merchant.start();
        adminHouse.start();
        getServer().getPluginManager().registerEvents(boutique, this);
        getServer().getPluginManager().registerEvents(social, this);
        getServer().getPluginManager().registerEvents(quests, this);
        getServer().getPluginManager().registerEvents(pvpZones, this);
        getServer().getPluginManager().registerEvents(cleShop, this);
        getServer().getPluginManager().registerEvents(adminPanel, this);
        getServer().getPluginManager().registerEvents(adminHouse, this);
        getServer().getPluginManager().registerEvents(new WelcomeManager(this), this);
        pubs.start();
        getServer().getPluginManager().registerEvents(destructeur, this);
        getServer().getPluginManager().registerEvents(heads, this);
        if (heads.isRecetteRevelee()) heads.registerSceptreRecipe();
        getCommand("revelerecettesceptre").setExecutor((sender, cmd, label, args) -> {
            if (!sender.isOp()) { sender.sendMessage("Réservé aux ops."); return true; }
            heads.revelerRecette();
            Bukkit.broadcast(Component.text("La recette du sceptre royal est révélée !", NamedTextColor.GOLD));
            return true;
        });
        getServer().getPluginManager().registerEvents(glow, this);
        getServer().getPluginManager().registerEvents(compteur, this);
        glow.start();
        getServer().getPluginManager().registerEvents(new PremiumMessages(premium), this);
        getServer().getPluginManager().registerEvents(new SellInventoryManager(base), this);
        getServer().getPluginManager().registerEvents(new MetierDisabler(), this);
        getServer().getPluginManager().registerEvents(new NoelManager(this), this);
        getCommand("casino").setExecutor(new CasinoManager(base, rubis));
        getCommand("renommerpass").setExecutor(new PassRenamer(premium));
        BackManager back = new BackManager();
        getCommand("back").setExecutor(back);
        getServer().getPluginManager().registerEvents(back, this);
        ContainerLogManager containerLogs = new ContainerLogManager(this);
        getCommand("containerlogs").setExecutor(containerLogs);
        getServer().getPluginManager().registerEvents(containerLogs, this);
        special.setLogs(containerLogs);
        getServer().getPluginManager().registerEvents(sharingan, this);
        getServer().getPluginManager().registerEvents(help, this);
        rp.setLang(lang);
        extra.start();
        special.registerRecipes();
        exalted.registerBookRecipe();
        getServer().getPluginManager().registerEvents(shopSearch, this);
        getServer().getPluginManager().registerEvents(tvMod, this);
        getServer().getPluginManager().registerEvents(mods, this);

        tab.refreshAll();
        tab.startRefreshTask();
        testWorld.start();
        villes.start();
        rubis.start();
        premium.start();
        rp.start();

        getLogger().info("ServerPlugin activé.");
    }

    @Override
    public void onDisable() {
        if (event != null) event.stop();
        if (countdown != null) countdown.stop();
        if (testWorld != null) testWorld.stop();
        if (villes != null) villes.stop();
        if (rp != null) rp.stop();
    }
}
