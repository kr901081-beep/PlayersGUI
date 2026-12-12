package com.example.playersgui;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PlayersGUI extends JavaPlugin implements Listener {

    // ===== Menu titles =====
    private static final String MAIN_TITLE   = "§8Players List";
    private static final String ACTION_TITLE = "§8Manage: ";
    private static final String BAN_TITLE    = "§8Ban: ";
    private static final String MUTE_TITLE   = "§8Mute: ";

    // ===== Durations (milliseconds, -1 = permanent) =====
    private static final long MIN  = 60_000L;
    private static final long HOUR = 60 * MIN;
    private static final long DAY  = 24 * HOUR;

    private static final long[] BAN_DURATIONS  = {DAY, 7 * DAY, 30 * DAY, -1};
    private static final String[] BAN_LABELS   = {"1 Day", "7 Days", "30 Days", "Permanent"};

    private static final long[] MUTE_DURATIONS = {10 * MIN, 30 * MIN, 7 * HOUR, 24 * HOUR, -1};
    private static final String[] MUTE_LABELS  = {"10 Minutes", "30 Minutes", "7 Hours", "24 Hours", "Permanent"};

    private static final long REASON_TIMEOUT_TICKS = 60 * 20L; // 60 seconds

    // UUID -> mute expiry in millis (-1 = permanent)
    private final Map<UUID, Long> muted = new ConcurrentHashMap<>();
    // admin UUID -> action waiting for a reason typed in chat
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    private enum Type { BAN, IPBAN, MUTE }

    private static class Pending {
        final Type type;
        final UUID targetId;
        final String targetName;
        final String ip;
        final long duration;
        BukkitTask timeout;

        Pending(Type type, UUID targetId, String targetName, String ip, long duration) {
            this.type = type;
            this.targetId = targetId;
            this.targetName = targetName;
            this.ip = ip;
            this.duration = duration;
        }
    }

    // ================= Lifecycle =================

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        loadMuted();
        getLogger().info("PlayersGUI enabled successfully!");
    }

    @Override
    public void onDisable() {
        saveMuted();
    }

    private void loadMuted() {
        long now = System.currentTimeMillis();
        // Old format: a plain list of UUIDs (treated as permanent mutes)
        if (getConfig().isList("muted")) {
            for (String s : getConfig().getStringList("muted")) {
                try { muted.put(UUID.fromString(s), -1L); } catch (IllegalArgumentException ignored) {}
            }
            return;
        }
        ConfigurationSection sec = getConfig().getConfigurationSection("muted");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                long expiry = sec.getLong(key, -1L);
                if (expiry == -1L || expiry > now) muted.put(UUID.fromString(key), expiry);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void saveMuted() {
        getConfig().set("muted", null);
        for (Map.Entry<UUID, Long> en : muted.entrySet()) {
            getConfig().set("muted." + en.getKey(), en.getValue());
        }
        saveConfig();
    }

    // ================= Command / Compass =================

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cThis command is for players only!");
            return true;
        }
        if (!player.hasPermission("playersgui.use")) {
            player.sendMessage("§cYou don't have permission to use this command!");
            return true;
        }
        openPlayersMenu(player, 0);
        return true;
    }

    @EventHandler
    public void onRightClick(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)
                && player.getInventory().getItemInMainHand().getType() == Material.COMPASS) {
            if (player.hasPermission("playersgui.use")) {
                e.setCancelled(true);
                openPlayersMenu(player, 0);
            }
        }
    }

    // ================= Menus =================

    private void openPlayersMenu(Player viewer, int page) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(p -> p.getName().toLowerCase()));

        int perPage = 45;
        int totalPages = Math.max(1, (int) Math.ceil((double) online.size() / perPage));
        if (page < 0) page = 0;
        if (page >= totalPages) page = totalPages - 1;

        Inventory inv = Bukkit.createInventory(null, 54, MAIN_TITLE + " §7(" + (page + 1) + "/" + totalPages + ")");

        int start = page * perPage;
        int end = Math.min(start + perPage, online.size());

        for (int i = start; i < end; i++) {
            Player p = online.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                meta.setOwningPlayer(p);
                meta.setDisplayName("§a" + p.getName());
                List<String> lore = new ArrayList<>();
                lore.add("§7Click to manage player");
                if (isMuted(p.getUniqueId())) lore.add("§c✔ Muted");
                meta.setLore(lore);
                head.setItemMeta(meta);
            }
            inv.setItem(i - start, head);
        }

        if (page > 0) inv.setItem(45, item(Material.ARROW, "§a◀ Previous Page", "§7Go to the previous page"));
        if (page < totalPages - 1) inv.setItem(53, item(Material.ARROW, "§aNext Page ▶", "§7Go to the next page"));

        viewer.openInventory(inv);
    }

    private void openActionsMenu(Player viewer, Player target) {
        Inventory inv = Bukkit.createInventory(null, 27, ACTION_TITLE + target.getName());
        inv.setItem(10, item(Material.BARRIER,     "§cBan",        "§7Choose ban duration and type"));
        inv.setItem(11, item(Material.ENDER_PEARL, "§bTeleport",   "§7Teleport to the player"));
        inv.setItem(12, item(Material.LEAD,        "§dBring",      "§7Teleport the player to you"));
        inv.setItem(14, item(Material.IRON_BOOTS,  "§eKick",       "§7Kick the player from the server"));
        inv.setItem(16, item(Material.NAME_TAG,    "§6Mute",       "§7Mute / unmute the player"));
        viewer.openInventory(inv);
    }

    private void openBanMenu(Player viewer, Player target) {
        Inventory inv = Bukkit.createInventory(null, 27, BAN_TITLE + target.getName());

        // Row 1: Ban (name + IP)
        for (int i = 0; i < 4; i++) {
            Material mat = (i == 3) ? Material.BARRIER : Material.CLOCK;
            inv.setItem(10 + i, item(mat, "§cBan §7- §e" + BAN_LABELS[i], "§7Bans the player name and IP"));
        }
        // Row 2: IP ban only
        for (int i = 0; i < 4; i++) {
            Material mat = (i == 3) ? Material.BEDROCK : Material.CLOCK;
            inv.setItem(19 + i, item(mat, "§4IP Ban §7- §e" + BAN_LABELS[i], "§7Bans only the IP (not the name)"));
        }
        viewer.openInventory(inv);
    }

    private void openMuteMenu(Player viewer, Player target) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_TITLE + target.getName());
        for (int i = 0; i < MUTE_DURATIONS.length; i++) {
            Material mat = (i == 4) ? Material.BARRIER : Material.CLOCK;
            inv.setItem(10 + i, item(mat, "§6Mute §7- §e" + MUTE_LABELS[i], "§7Mutes the player in chat"));
        }
        if (isMuted(target.getUniqueId())) {
            inv.setItem(16, item(Material.LIME_DYE, "§aUnmute", "§7Remove the mute from this player"));
        }
        viewer.openInventory(inv);
    }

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

    private boolean isPluginMenu(String title) {
        return title.startsWith(MAIN_TITLE) || title.startsWith(ACTION_TITLE)
                || title.startsWith(BAN_TITLE) || title.startsWith(MUTE_TITLE);
    }

    // ================= Click handling =================

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        if (isPluginMenu(e.getView().getTitle())) e.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;
        String title = e.getView().getTitle();
        if (!isPluginMenu(title)) return;

        e.setCancelled(true);
        if (!player.hasPermission("playersgui.use")) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getView().getTopInventory().getSize()) return;

        ItemStack current = e.getCurrentItem();
        if (current == null || current.getType() == Material.AIR) return;

        // ---------- Main menu ----------
        if (title.startsWith(MAIN_TITLE)) {
            if (current.getType() == Material.PLAYER_HEAD) {
                SkullMeta meta = (SkullMeta) current.getItemMeta();
                if (meta != null && meta.getOwningPlayer() != null) {
                    Player target = meta.getOwningPlayer().getPlayer();
                    if (target != null && target.isOnline()) {
                        openActionsMenu(player, target);
                    } else {
                        player.sendMessage("§cThat player left the server!");
                        player.closeInventory();
                    }
                }
            } else if (current.getType() == Material.ARROW) {
                int currentPage = 0;
                try {
                    String pageStr = title.split("\\(")[1].split("/")[0];
                    currentPage = Integer.parseInt(pageStr) - 1;
                } catch (Exception ignored) {}
                if (slot == 53) openPlayersMenu(player, currentPage + 1);
                else if (slot == 45) openPlayersMenu(player, currentPage - 1);
            }
            return;
        }

        // ---------- Resolve target for the other menus ----------
        String prefix = title.startsWith(ACTION_TITLE) ? ACTION_TITLE
                : title.startsWith(BAN_TITLE) ? BAN_TITLE : MUTE_TITLE;
        Player target = Bukkit.getPlayerExact(title.substring(prefix.length()));
        if (target == null) {
            player.sendMessage("§cThat player left the server!");
            player.closeInventory();
            return;
        }
        if (target.hasPermission("playersgui.exempt") || target.equals(player)) {
            player.sendMessage("§cYou can't use this on that player!");
            player.closeInventory();
            return;
        }

        // ---------- Manage menu ----------
        if (prefix.equals(ACTION_TITLE)) {
            switch (current.getType()) {
                case BARRIER -> openBanMenu(player, target);
                case NAME_TAG -> openMuteMenu(player, target);
                case ENDER_PEARL -> {
                    player.teleport(target.getLocation());
                    player.sendMessage("§aTeleported to " + target.getName());
                    player.closeInventory();
                }
                case LEAD -> {
                    target.teleport(player.getLocation());
                    player.sendMessage("§aBrought " + target.getName() + " to you");
                    target.sendMessage("§eYou were teleported by " + player.getName());
                    player.closeInventory();
                }
                case IRON_BOOTS -> {
                    target.kickPlayer("§cYou have been kicked from the server!");
                    player.sendMessage("§aKicked " + target.getName());
                    player.closeInventory();
                }
                default -> {}
            }
            return;
        }

        // ---------- Ban menu ----------
        if (prefix.equals(BAN_TITLE)) {
            int idx = switch (slot) {
                case 10 -> 0; case 11 -> 1; case 12 -> 2; case 13 -> 3;
                case 19 -> 4; case 20 -> 5; case 21 -> 6; case 22 -> 7;
                default -> -1;
            };
            if (idx == -1) return;

            Type type = idx < 4 ? Type.BAN : Type.IPBAN;
            long duration = BAN_DURATIONS[idx % 4];
            String ip = target.getAddress() != null && target.getAddress().getAddress() != null
                    ? target.getAddress().getAddress().getHostAddress() : null;

            if (type == Type.IPBAN && ip == null) {
                player.sendMessage("§cCan't get the player's IP.");
                player.closeInventory();
                return;
            }
            startReasonPrompt(player, new Pending(type, target.getUniqueId(), target.getName(), ip, duration));
            return;
        }

        // ---------- Mute menu ----------
        if (prefix.equals(MUTE_TITLE)) {
            if (slot == 16) {
                if (muted.remove(target.getUniqueId()) != null) {
                    saveMuted();
                    player.sendMessage("§aUnmuted " + target.getName());
                    target.sendMessage("§aYou have been unmuted!");
                }
                player.closeInventory();
                return;
            }
            int idx = slot - 10;
            if (idx < 0 || idx >= MUTE_DURATIONS.length) return;
            startReasonPrompt(player, new Pending(Type.MUTE, target.getUniqueId(), target.getName(), null, MUTE_DURATIONS[idx]));
        }
    }

    // ================= Reason prompt =================

    private void startReasonPrompt(Player admin, Pending p) {
        Pending old = pending.remove(admin.getUniqueId());
        if (old != null && old.timeout != null) old.timeout.cancel();

        pending.put(admin.getUniqueId(), p);
        admin.closeInventory();

        String what = switch (p.type) {
            case BAN -> "ban";
            case IPBAN -> "IP ban";
            case MUTE -> "mute";
        };
        admin.sendMessage("§8§m                                        ");
        admin.sendMessage("§eType the §6reason §efor the " + what + " of §c" + p.targetName
                + " §7(" + formatDuration(p.duration) + ")§e in chat.");
        admin.sendMessage("§7You have 60 seconds. Type §ccancel §7to abort.");
        admin.sendMessage("§8§m                                        ");

        p.timeout = Bukkit.getScheduler().runTaskLater(this, () -> {
            if (pending.remove(admin.getUniqueId(), p)) {
                admin.sendMessage("§cTime's up! The action was cancelled.");
            }
        }, REASON_TIMEOUT_TICKS);
    }

    private void execute(Player admin, Pending p, String reason) {
        Date expires = p.duration < 0 ? null : new Date(System.currentTimeMillis() + p.duration);
        String durationText = formatDuration(p.duration);
        Player target = Bukkit.getPlayer(p.targetId);

        switch (p.type) {
            case BAN -> {
                String kickMsg = "§cYou have been banned!\n§7Reason: §f" + reason + "\n§7Duration: §f" + durationText;
                Bukkit.getBanList(BanList.Type.NAME).addBan(p.targetName, reason, expires, admin.getName());
                if (p.ip != null) Bukkit.getBanList(BanList.Type.IP).addBan(p.ip, reason, expires, admin.getName());
                if (target != null) target.kickPlayer(kickMsg);
                admin.sendMessage("§aBanned §c" + p.targetName + " §a(name + IP) for §e" + durationText
                        + "§a. Reason: §f" + reason);
            }
            case IPBAN -> {
                String kickMsg = "§cYour IP has been banned!\n§7Reason: §f" + reason + "\n§7Duration: §f" + durationText;
                Bukkit.getBanList(BanList.Type.IP).addBan(p.ip, reason, expires, admin.getName());
                if (target != null) target.kickPlayer(kickMsg);
                admin.sendMessage("§aIP banned §c" + p.ip + " §a(" + p.targetName + ") for §e" + durationText
                        + "§a. Reason: §f" + reason);
            }
            case MUTE -> {
                muted.put(p.targetId, p.duration < 0 ? -1L : System.currentTimeMillis() + p.duration);
                saveMuted();
                if (target != null) {
                    target.sendMessage("§cYou have been muted for §e" + durationText + "§c. Reason: §f" + reason);
                }
                admin.sendMessage("§aMuted §c" + p.targetName + " §afor §e" + durationText
                        + "§a. Reason: §f" + reason);
            }
        }
    }

    // ================= Chat =================

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();

        // 1) Admin is typing a reason
        Pending p = pending.remove(player.getUniqueId());
        if (p != null) {
            e.setCancelled(true);
            if (p.timeout != null) p.timeout.cancel();
            String msg = e.getMessage().trim();

            if (msg.equalsIgnoreCase("cancel")) {
                player.sendMessage("§cAction cancelled.");
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> execute(player, p, msg));
            return;
        }

        // 2) Muted player
        Long expiry = muted.get(player.getUniqueId());
        if (expiry != null) {
            if (expiry != -1L && expiry <= System.currentTimeMillis()) {
                muted.remove(player.getUniqueId()); // expired
                return;
            }
            e.setCancelled(true);
            long left = expiry == -1L ? -1L : expiry - System.currentTimeMillis();
            player.sendMessage("§cYou are muted! Time left: §e" + formatDuration(left));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Pending p = pending.remove(e.getPlayer().getUniqueId());
        if (p != null && p.timeout != null) p.timeout.cancel();
    }

    // ================= Helpers =================

    private boolean isMuted(UUID id) {
        Long expiry = muted.get(id);
        if (expiry == null) return false;
        if (expiry != -1L && expiry <= System.currentTimeMillis()) {
            muted.remove(id);
            return false;
        }
        return true;
    }

    private String formatDuration(long ms) {
        if (ms < 0) return "Permanent";
        long days = ms / DAY;
        long hours = (ms % DAY) / HOUR;
        long mins = (ms % HOUR) / MIN;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (mins > 0) sb.append(mins).append("m");
        String out = sb.toString().trim();
        return out.isEmpty() ? "less than 1m" : out;
    }
}

