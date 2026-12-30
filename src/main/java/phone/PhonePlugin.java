package phone;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.map.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PhonePlugin extends JavaPlugin implements Listener {
    private static class Video {
        final String author, text;
        final Set<UUID> likes = new HashSet<>();
        Video(String a, String t) { author = a; text = t; }
    }
    private static class Menu implements InventoryHolder {
        final String type;
        final Map<Integer, Runnable> buttons = new HashMap<>();
        Inventory inv;
        Menu(String type) { this.type = type; }
        public Inventory getInventory() { return inv; }
    }

    private final List<Video> videos = new ArrayList<>();
    private final Map<UUID, List<String>> inbox = new HashMap<>();
    // what the player's next chat line is for
    private final Map<UUID, java.util.function.Consumer<String>> typing = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastPhoto = new HashMap<>();
    private NamespacedKey key;

    @Override public void onEnable() {
        key = new NamespacedKey(this, "phone");
        getServer().getPluginManager().registerEvents(this, this);
        videos.add(new Video("CreeperKid", "POV: you hear sssss behind you"));
        videos.add(new Video("DiamondDan", "Mining straight down. What could go wrong?"));
        videos.add(new Video("VillagerVibes", "Hrmm. Hrmmmm. (dance trend)"));
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (!(s instanceof Player p)) return true;
        ItemStack phone = item(Material.RECOVERY_COMPASS, "Phone", "Right-click to open");
        ItemMeta m = phone.getItemMeta();
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        phone.setItemMeta(m);
        p.getInventory().addItem(phone);
        return true;
    }

    @EventHandler public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack i = e.getItem();
        if (i == null || !i.hasItemMeta() || !i.getItemMeta().getPersistentDataContainer().has(key)) return;
        e.setCancelled(true);
        home(e.getPlayer());
    }

    private static ItemStack item(Material mat, String name, String... lore) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.displayName(Component.text(name, NamedTextColor.AQUA));
        m.lore(Arrays.stream(lore).map(l -> (Component) Component.text(l, NamedTextColor.GRAY)).toList());
        i.setItemMeta(m);
        return i;
    }

    private Menu menu(String type, int size) {
        Menu m = new Menu(type);
        m.inv = Bukkit.createInventory(m, size, Component.text(type));
        return m;
    }

    private void button(Menu m, int slot, ItemStack icon, Runnable action) {
        m.inv.setItem(slot, icon);
        m.buttons.put(slot, action);
    }

    private void home(Player p) {
        Menu m = menu("Phone", 27);
        button(m, 11, item(Material.WRITABLE_BOOK, "Messages"), () -> messages(p));
        button(m, 13, item(Material.MUSIC_DISC_CAT, "TikTok"), () -> tiktok(p, 0));
        button(m, 15, item(Material.SPYGLASS, "Camera", "Takes a picture of what you see"), () -> {
            p.closeInventory();
            photo(p);
        });
        p.openInventory(m.inv);
    }

    private void messages(Player p) {
        Menu m = menu("Messages", 54);
        int slot = 0;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(p) || !p.canSee(other) || slot >= 45) continue;
            ItemStack head = item(Material.PLAYER_HEAD, other.getName(), "Click to text");
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(other);
            head.setItemMeta(sm);
            UUID to = other.getUniqueId();
            button(m, slot++, head, () -> ask(p, "Type your text in chat (or 'cancel').", text -> {
                Player t = Bukkit.getPlayer(to);
                if (t == null) { p.sendMessage("They went offline."); return; }
                log(t, p.getName() + ": " + text);
                log(p, "To " + t.getName() + ": " + text);
                t.sendMessage(Component.text("[Phone] " + p.getName() + ": " + text, NamedTextColor.GREEN));
                p.sendMessage(Component.text("[Phone] Sent to " + t.getName(), NamedTextColor.GRAY));
            }));
        }
        List<String> mine = inbox.getOrDefault(p.getUniqueId(), List.of());
        button(m, 49, item(Material.PAPER, "Recent texts", mine.toArray(new String[0])), () -> {});
        button(m, 45, item(Material.ARROW, "Back"), () -> home(p));
        p.openInventory(m.inv);
    }

    private void log(Player p, String line) {
        List<String> l = inbox.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        l.add(line);
        if (l.size() > 10) l.remove(0);
    }

    private void tiktok(Player p, int n) {
        Menu m = menu("TikTok", 27);
        int i = Math.floorMod(n, videos.size());
        Video v = videos.get(i);
        boolean liked = v.likes.contains(p.getUniqueId());
        button(m, 13, item(Material.PAINTING, "@" + v.author, v.text), () -> {});
        button(m, 15, item(liked ? Material.RED_DYE : Material.GRAY_DYE, "Likes: " + v.likes.size()), () -> {
            if (!v.likes.remove(p.getUniqueId())) v.likes.add(p.getUniqueId());
            tiktok(p, i);
        });
        button(m, 10, item(Material.ARROW, "Previous"), () -> tiktok(p, i - 1));
        button(m, 16, item(Material.ARROW, "Next"), () -> tiktok(p, i + 1));
        button(m, 22, item(Material.FEATHER, "Post a video"), () -> ask(p, "Type your caption in chat (or 'cancel').", text -> {
            videos.add(new Video(p.getName(), text));
            if (videos.size() > 100) videos.remove(0);
            tiktok(p, videos.size() - 1);
        }));
        button(m, 18, item(Material.BARRIER, "Home"), () -> home(p));
        p.openInventory(m.inv);
    }

    private void ask(Player p, String prompt, java.util.function.Consumer<String> then) {
        p.closeInventory();
        p.sendMessage(Component.text(prompt, NamedTextColor.YELLOW));
        typing.put(p.getUniqueId(), then);
    }

    @EventHandler(priority = EventPriority.LOW) public void onChat(AsyncChatEvent e) {
        var then = typing.remove(e.getPlayer().getUniqueId());
        if (then == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        if (!text.equalsIgnoreCase("cancel")) Bukkit.getScheduler().runTask(this, () -> then.accept(text));
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        Runnable r = m.buttons.get(e.getRawSlot());
        if (r != null) Bukkit.getScheduler().runTask(this, r);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    private void photo(Player p) {
        long now = System.currentTimeMillis();
        if (now - lastPhoto.getOrDefault(p.getUniqueId(), 0L) < 5000) { p.sendMessage("Camera is cooling down."); return; }
        lastPhoto.put(p.getUniqueId(), now);

        Location eye = p.getEyeLocation();
        World w = p.getWorld();
        Vector f = eye.getDirection();
        double yaw = Math.toRadians(eye.getYaw());
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vector up = right.clone().crossProduct(f);
        java.awt.Color[] pixels = new java.awt.Color[64 * 64];
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            Vector d = f.clone().add(right.clone().multiply((x - 31.5) / 45)).add(up.clone().multiply((31.5 - y) / 45)).normalize();
            RayTraceResult hit = w.rayTraceBlocks(eye, d, 48, FluidCollisionMode.ALWAYS, true);
            java.awt.Color c = new java.awt.Color(135, 190, 255); // sky
            if (hit != null && hit.getHitBlock() != null) {
                Color mc = hit.getHitBlock().getBlockData().getMapColor();
                BlockFace face = hit.getHitBlockFace();
                double shade = face == BlockFace.UP ? 1 : face == BlockFace.DOWN ? 0.5
                        : face == BlockFace.EAST || face == BlockFace.WEST ? 0.65 : 0.8;
                c = new java.awt.Color((int) (mc.getRed() * shade), (int) (mc.getGreen() * shade), (int) (mc.getBlue() * shade));
            }
            pixels[y * 64 + x] = c;
        }

        MapView view = Bukkit.createMap(w);
        new ArrayList<>(view.getRenderers()).forEach(view::removeRenderer);
        view.addRenderer(new MapRenderer() {
            @Override public void render(MapView mv, MapCanvas canvas, Player viewer) {
                for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++)
                    canvas.setPixelColor(x, y, pixels[(y / 2) * 64 + x / 2]);
            }
        });
        ItemStack map = item(Material.FILLED_MAP, "Photo by " + p.getName());
        MapMeta mm = (MapMeta) map.getItemMeta();
        mm.setMapView(view);
        map.setItemMeta(mm);
        p.getInventory().addItem(map).values().forEach(left -> w.dropItem(p.getLocation(), left));
        p.playSound(p, Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1, 1);
    }
}
