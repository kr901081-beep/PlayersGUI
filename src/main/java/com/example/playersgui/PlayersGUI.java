package com.example.playersgui;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class PlayersGUI extends JavaPlugin implements Listener {

    private static final String MAIN_TITLE = "§8قائمة اللاعبين";
    private static final String ACTION_TITLE = "§8إدارة: ";

    private final Set<UUID> muted = new HashSet<>();

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        for (String s : getConfig().getStringList("muted")) {
            try { muted.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) {}
        }
        getLogger().info("PlayersGUI تم تشغيله بنجاح!");
    }

    @Override
    public void onDisable() {
        List<String> list = new ArrayList<>();
        for (UUID uuid : muted) list.add(uuid.toString());
        getConfig().set("muted", list);
        saveConfig();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("هذا الأمر للاعبين فقط!");
            return true;
        }
        if (!player.hasPermission("playersgui.use")) {
            player.sendMessage("§cليس لديك صلاحية!");
            return true;
        }
        openPlayersMenu(player);
        return true;
    }

    private void openPlayersMenu(Player viewer) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        int size = Math.min(54, Math.max(9, (int) Math.ceil(online.size() / 9.0) * 9));
        Inventory inv = Bukkit.createInventory(null, size, MAIN_TITLE);

        for (Player p : online) {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(p);
            meta.setDisplayName("§a" + p.getName());
            List<String> lore = new ArrayList<>();
            lore.add("§7اضغط لإدارة اللاعب");
            if (muted.contains(p.getUniqueId())) lore.add("§c✔ مكتوم");
            meta.setLore(lore);
            head.setItemMeta(meta);
            inv.addItem(head);
        }
        viewer.openInventory(inv);
    }

    private void openActionsMenu(Player viewer, Player target) {
        Inventory inv = Bukkit.createInventory(null, 27, ACTION_TITLE + target.getName());
        inv.setItem(10, item(Material.BARRIER,     "§cحظر (Ban)",      "§7حظر اللاعب نهائياً"));
        inv.setItem(11, item(Material.ENDER_PEARL, "§bانتقال (Teleport)", "§7انتقل إلى موقع اللاعب"));
        inv.setItem(12, item(Material.LEAD,        "§dسحب (Bring)",    "§7اسحب اللاعب إلى موقعك"));
        inv.setItem(14, item(Material.IRON_BOOTS,  "§eطرد (Kick)",     "§7طرد اللاعب من السيرفر"));
        inv.setItem(16, item(Material.NAME_TAG,    "§6كتم/إلغاء (Mute)", "§7كتم اللاعب أو إلغاء كتمه"));
        viewer.openInventory(inv);
    }

    private ItemStack item(Material mat, String name, String lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(Collections.singletonList(lore));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;
        String title = e.getView().getTitle();

        if (title.equals(MAIN_TITLE)) {
            e.setCancelled(true);
            ItemStack current = e.getCurrentItem();
            if (current == null || current.getType() != Material.PLAYER_HEAD) return;

            String name = ChatColor.stripColor(current.getItemMeta().getDisplayName());
            Player target = Bukkit.getPlayerExact(name);
            if (target == null) {
                player.sendMessage("§cهذا اللاعب خرج من السيرفر!");
                player.closeInventory();
                return;
            }
            openActionsMenu(player, target);
        }
        else if (title.startsWith(ACTION_TITLE)) {
            e.setCancelled(true);
            ItemStack current = e.getCurrentItem();
            if (current == null) return;

            String targetName = title.substring(ACTION_TITLE.length());
            Player target = Bukkit.getPlayerExact(targetName);
            if (target == null) {
                player.sendMessage("§cهذا اللاعب خرج من السيرفر!");
                player.closeInventory();
                return;
            }

            switch (current.getType()) {
                case BARRIER -> {
                    Bukkit.getBanList(BanList.Type.NAME)
                          .addBan(target.getName(), "§cتم حظرك من السيرفر!", null, player.getName());
                    target.kickPlayer("§cتم حظرك من السيرفر!");
                    player.sendMessage("§aتم حظر " + target.getName());
                    player.closeInventory();
                }
                case ENDER_PEARL -> {
                    player.teleport(target.getLocation());
                    player.sendMessage("§aتم نقلك إلى " + target.getName());
                    player.closeInventory();
                }
                case LEAD -> {
                    target.teleport(player.getLocation());
                    player.sendMessage("§aتم سحب " + target.getName() + " إليك");
                    target.sendMessage("§eتم سحبك بواسطة " + player.getName());
                    player.closeInventory();
                }
                case IRON_BOOTS -> {
                    target.kickPlayer("§cتم طردك من السيرفر!");
                    player.sendMessage("§aتم طرد " + target.getName());
                    player.closeInventory();
                }
                case NAME_TAG -> {
                    if (muted.remove(target.getUniqueId())) {
                        player.sendMessage("§aتم إلغاء كتم " + target.getName());
                        target.sendMessage("§aتم إلغاء كتمك!");
                    } else {
                        muted.add(target.getUniqueId());
                        player.sendMessage("§aتم كتم " + target.getName());
                        target.sendMessage("§cتم كتمك!");
                    }
                    player.closeInventory();
                }
                default -> {}
            }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        if (muted.contains(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cأنت مكتوم! لا يمكنك التحدث.");
        }
    }
}
