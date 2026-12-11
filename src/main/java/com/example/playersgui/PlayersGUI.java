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
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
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
        openPlayersMenu(player, 0); // فتح الصفحة الأولى
        return true;
    }

    // 1. فتح القائمة عن طريق البوصلة (كليك يمين)
    @EventHandler
    public void onRightClick(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        // إذا كان ماسك بوصلة وضغط كليك يمين
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) 
                && player.getInventory().getItemInMainHand().getType() == Material.COMPASS) {
            
            if (player.hasPermission("playersgui.use")) {
                e.setCancelled(true); // يمنع استخدام البوصلة على البلوكات
                openPlayersMenu(player, 0);
            }
        }
    }

    // 2. دالة فتح القائمة الرئيسية (مع نظام الصفحات)
    private void openPlayersMenu(Player viewer, int page) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        int playersPerPage = 45; // 45 لاعب بالصفحة (الباقي أزرار)
        int totalPages = (int) Math.ceil((double) online.size() / playersPerPage);
        if (totalPages == 0) totalPages = 1;

        // التأكد من رقم الصفحة
        if (page < 0) page = 0;
        if (page >= totalPages) page = totalPages - 1;

        // إنشاء القائمة بحجم 54 دائماً عشان الأزرار
        String title = MAIN_TITLE + " §7(" + (page + 1) + "/" + totalPages + ")";
        Inventory inv = Bukkit.createInventory(null, 54, title);

        int startIndex = page * playersPerPage;
        int endIndex = Math.min(startIndex + playersPerPage, online.size());

        // تعبئة رؤوس اللاعبين
        for (int i = startIndex; i < endIndex; i++) {
            Player p = online.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                meta.setOwningPlayer(p);
                meta.setDisplayName("§a" + p.getName());
                List<String> lore = new ArrayList<>();
                lore.add("§7اضغط لإدارة اللاعب");
                if (muted.contains(p.getUniqueId())) lore.add("§c✔ مكتوم");
                meta.setLore(lore);
                head.setItemMeta(meta);
            }
            inv.setItem(i - startIndex, head);
        }

        // أزرار التنقل (السابق والتالي)
        if (page > 0) {
            inv.setItem(45, item(Material.ARROW, "§a◀ الصفحة السابقة", "§7اذهب للصفحة السابقة"));
        }
        if (page < totalPages - 1) {
            inv.setItem(53, item(Material.ARROW, "§aالصفحة التالية ▶", "§7اذهب للصفحة التالية"));
        }

        viewer.openInventory(inv);
    }

    // 3. دالة فتح قائمة الخيارات (إدارة اللاعب)
    private void openActionsMenu(Player viewer, Player target) {
        Inventory inv = Bukkit.createInventory(null, 27, ACTION_TITLE + target.getName());
        
        inv.setItem(10, item(Material.BARRIER,     "§cحظر (Ban)",          "§7حظر اللاعب نهائياً"));
        inv.setItem(11, item(Material.ENDER_PEARL, "§bانتقال (Teleport)",  "§7انتقل إلى موقع اللاعب"));
        inv.setItem(12, item(Material.LEAD,        "§dسحب (Bring)",        "§7اسحب اللاعب إلى موقعك"));
        inv.setItem(14, item(Material.IRON_BOOTS,  "§eطرد (Kick)",         "§7طرد اللاعب من السيرفر"));
        inv.setItem(15, item(Material.BEDROCK,     "§4حظر الآيبي (Ban IP)","§7حظر الآيبي الخاص باللاعب"));
        inv.setItem(16, item(Material.NAME_TAG,    "§6كتم/إلغاء (Mute)",   "§7كتم اللاعب أو إلغاء كتمه"));
        
        viewer.openInventory(inv);
    }

    // دالة مساعدة لصنع الأغراض
    private ItemStack item(Material mat, String name, String lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Collections.singletonList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    // 4. التعامل مع الضغطات
    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;
        String title = e.getView().getTitle();
        ItemStack current = e.getCurrentItem();

        // --- إذا كان في القائمة الرئيسية ---
        if (title.startsWith(MAIN_TITLE)) {
            e.setCancelled(true);
            if (current == null || current.getType() == Material.AIR) return;

            // إذا ضغط على رأس لاعب
            if (current.getType() == Material.PLAYER_HEAD) {
                SkullMeta meta = (SkullMeta) current.getItemMeta();
                if (meta != null && meta.getOwningPlayer() != null) {
                    Player target = meta.getOwningPlayer().getPlayer();
                    if (target != null && target.isOnline()) {
                        openActionsMenu(player, target);
                    } else {
                        player.sendMessage("§cهذا اللاعب خرج من السيرفر!");
                        player.closeInventory();
                    }
                }
            }
            // إذا ضغط على أزرار التنقل
            else if (current.getType() == Material.ARROW) {
                int currentPage = 0;
                try {
                    // استخراج رقم الصفحة من العنوان
                    String pageStr = title.split("\\(")[1].split("/")[0];
                    currentPage = Integer.parseInt(pageStr) - 1;
                } catch (Exception ignored) {}

                if (current.getItemMeta().getDisplayName().contains("التالية")) {
                    openPlayersMenu(player, currentPage + 1);
                } else if (current.getItemMeta().getDisplayName().contains("السابقة")) {
                    openPlayersMenu(player, currentPage - 1);
                }
            }
        }
        // --- إذا كان في قائمة الإدارة ---
        else if (title.startsWith(ACTION_TITLE)) {
            e.setCancelled(true);
            if (current == null || current.getType() == Material.AIR) return;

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
                case BEDROCK -> { // حظر الآيبي
                    if (target.getAddress() != null && target.getAddress().getAddress() != null) {
                        String ip = target.getAddress().getAddress().getHostAddress();
                        Bukkit.getBanList(BanList.Type.IP)
                              .addBan(ip, "§cتم حظر الآيبي الخاص بك!", null, player.getName());
                        target.kickPlayer("§cتم حظر الآيبي الخاص بك!");
                        player.sendMessage("§4تم حظر الآيبي: §c" + ip);
                    } else {
                        player.sendMessage("§cلا يمكن حظر الآيبي (اللاعب غير متصل).");
                    }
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
