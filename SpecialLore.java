package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Ajoute en rouge, sous le nom de l'objet, la liste de ses enchantements (surtout les hors vanilla). */
public final class SpecialLore {

    private SpecialLore() {
    }

    private static String nom(Enchantment e) {
        String k = e.getKey().getKey();
        return switch (k) {
            case "efficiency" -> "Efficacité";
            case "protection" -> "Protection";
            case "unbreaking" -> "Solidité";
            case "fortune" -> "Fortune";
            case "sharpness" -> "Tranchant";
            default -> k;
        };
    }

    private static String romain(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }

    public static ItemStack apply(ItemStack item) {
        if (item == null || item.getEnchantments().isEmpty()) return item;
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        for (Map.Entry<Enchantment, Integer> en : item.getEnchantments().entrySet()) {
            lore.add(Component.text(nom(en.getKey()) + " " + romain(en.getValue()), NamedTextColor.RED));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
