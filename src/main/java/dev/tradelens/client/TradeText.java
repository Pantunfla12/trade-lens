package dev.tradelens.client;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Human-readable descriptions of villagers and their offers. */
public final class TradeText {
    private TradeText() {
    }

    /** "Mending, Unbreaking III" for enchanted books/items, otherwise "12 Emerald". */
    public static Component describeResult(ItemStack result) {
        List<Component> enchantments = enchantments(result);
        if (!enchantments.isEmpty()) {
            MutableComponent text = Component.empty();
            for (int i = 0; i < enchantments.size(); i++) {
                if (i > 0) {
                    text.append(", ");
                }
                text.append(enchantments.get(i));
            }
            return text;
        }
        MutableComponent name = result.getHoverName().copy();
        return result.getCount() > 1 ? Component.literal(result.getCount() + " ").append(name) : name;
    }

    /** Enchantment names stored in a book or applied to an item. */
    public static List<Component> enchantments(ItemStack stack) {
        List<Component> names = new ArrayList<>();
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        ItemEnchantments applied = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (ItemEnchantments enchantments : List.of(stored, applied)) {
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
                names.add(Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
            }
        }
        return names;
    }

    /** One enchantment on an item: registry id (for grouping), level and display name. */
    public record EnchantmentEntry(String id, int level, Component name) {
    }

    public static List<EnchantmentEntry> enchantmentEntries(ItemStack stack) {
        List<EnchantmentEntry> entries = new ArrayList<>();
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        ItemEnchantments applied = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (ItemEnchantments enchantments : List.of(stored, applied)) {
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
                String id = entry.getKey().unwrapKey().map(k -> k.identifier().toString()).orElse("?");
                entries.add(new EnchantmentEntry(id, entry.getIntValue(), Enchantment.getFullname(entry.getKey(), entry.getIntValue())));
            }
        }
        return entries;
    }

    /** Lower-case text of every result in the offers, for the finder search. */
    public static String searchText(KnownVillager known) {
        if (known.searchText == null) {
            StringBuilder text = new StringBuilder(professionName(known.profession()).getString());
            if (known.customName() != null) {
                text.append(' ').append(known.customName());
            }
            if (known.offers() != null) {
                for (MerchantOffer offer : known.offers()) {
                    text.append(' ').append(describeResult(offer.getResult()).getString());
                    text.append(' ').append(offer.getResult().getHoverName().getString());
                }
            }
            known.searchText = text.toString().toLowerCase(Locale.ROOT);
        }
        return known.searchText;
    }

    /** Short summary of a villager's offers, prioritising enchantments. */
    public static String summary(MerchantOffers offers, int maxItems) {
        List<String> parts = new ArrayList<>();
        for (MerchantOffer offer : offers) {
            List<Component> enchantments = enchantments(offer.getResult());
            if (!enchantments.isEmpty()) {
                enchantments.forEach(e -> parts.add(e.getString()));
            }
        }
        if (parts.isEmpty()) {
            for (MerchantOffer offer : offers) {
                parts.add(offer.getResult().getHoverName().getString());
            }
        }
        List<String> limited = parts.size() > maxItems ? parts.subList(0, maxItems) : parts;
        String joined = String.join(", ", limited);
        return parts.size() > maxItems ? joined + ", +" + (parts.size() - maxItems) : joined;
    }

    public static Component professionName(String professionId) {
        if (professionId.equals("minecraft:wandering_trader")) {
            return Component.translatable("entity.minecraft.wandering_trader");
        }
        Identifier id = Identifier.tryParse(professionId);
        if (id != null) {
            VillagerProfession profession = BuiltInRegistries.VILLAGER_PROFESSION.getValue(id);
            if (profession != null) {
                return profession.name();
            }
        }
        return Component.translatable("entity.minecraft.villager");
    }

    /** "Librarian · Expert" (or the villager's custom name). */
    public static Component title(KnownVillager known) {
        MutableComponent title = known.customName() != null
                ? Component.literal(known.customName())
                : professionName(known.profession()).copy();
        if (known.level() > 0) {
            title.append(" · ").append(Component.translatable("merchant.level." + known.level()));
        }
        return title;
    }
}
