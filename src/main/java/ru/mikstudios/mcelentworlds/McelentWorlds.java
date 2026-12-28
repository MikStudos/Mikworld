package ru.mikstudios.mcelentworlds;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.util.*;

public final class McelentWorlds extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private NamespacedKey glassKey, npcKey;
    private final Map<String, UUID> npcs = new HashMap<>();
    private final Map<String, Long> cooldown = new HashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        glassKey = new NamespacedKey(this, "mw_glass_world");
        npcKey = new NamespacedKey(this, "mw_npc_name");
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("mw")).setExecutor(this);
        Objects.requireNonNull(getCommand("mw")).setTabCompleter(this);
        loadNpcs();
        getLogger().info("McelentWorlds enabled.");
    }

    @Override public void onDisable() { saveConfig(); }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("mcelentworlds.admin")) return true;
        s.sendMessage("§cНет прав. Нужно mcelentworlds.admin.");
        return false;
    }
    private void msg(CommandSender s, String m) { s.sendMessage("§8[§bMcelent§8] §f" + m); }
    private String key(String s) { return s.toLowerCase(Locale.ROOT); }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (a.length == 0) { msg(sender, "§b/mw createworld <мир> §7| §b/mw createglass <мир> <цвет> §7| §b/mw glass"); return true; }
        if (a[0].equalsIgnoreCase("glass") && a.length == 1) {
            if (sender instanceof Player p) openGlassMenu(p); else msg(sender, "Команда только для игрока.");
            return true;
        }
        if (!admin(sender)) return true;
        if (a[0].equalsIgnoreCase("createworld") && a.length >= 2) {
            String name = a[1];
            if (!name.matches("[A-Za-z0-9_-]+")) { msg(sender, "Используй только буквы, цифры, _ и -."); return true; }
            World existing = Bukkit.getWorld(name);
            if (existing != null) { msg(sender, "Мир §b" + name + " §fуже загружен."); return true; }
            File folder = new File(Bukkit.getWorldContainer(), name);
            if (folder.exists() && !new File(folder, "level.dat").exists()) { msg(sender, "Папка найдена, но level.dat отсутствует. Проверь файлы мира."); return true; }
            World world = Bukkit.createWorld(new WorldCreator(name));
            if (world == null) msg(sender, "Не удалось создать или загрузить мир " + name + ".");
            else { getConfig().set("worlds." + key(name), name); saveConfig(); msg(sender, "Мир §b" + name + " §fсоздан/загружен."); }
            return true;
        }
        if (a[0].equalsIgnoreCase("createglass") && a.length >= 3) {
            if (!(sender instanceof Player p)) { msg(sender, "Команда только для игрока."); return true; }
            String worldName = a[1];
            if (Bukkit.getWorld(worldName) == null) { msg(sender, "Сначала создай или загрузи мир через /mw createworld " + worldName); return true; }
            Material color = glassMaterial(a[2]);
            if (color == null) { msg(sender, "Неизвестный цвет. Например: green, red, blue, purple, white."); return true; }
            ItemStack item = new ItemStack(color);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName("§bТелепорт: §f" + worldName);
            meta.setLore(List.of("§7Поставь это стекло на землю.", "§7Касание блока переносит в мир §b" + worldName));
            meta.getPersistentDataContainer().set(glassKey, PersistentDataType.STRING, worldName);
            item.setItemMeta(meta); p.getInventory().addItem(item);
            msg(p, "Стекло для мира §b" + worldName + " §fвыдано. Поставь его в нужном месте.");
            return true;
        }
        if (a[0].equalsIgnoreCase("createnps") && a.length >= 2) {
            if (!(sender instanceof Player p)) { msg(sender, "Команда только для игрока."); return true; }
            String name = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
            createNpc(p, name); return true;
        }
        if (a[0].equalsIgnoreCase("nps") && a.length >= 3) {
            String name = a[1]; String action = a[2].toLowerCase(Locale.ROOT);
            if (action.equals("skin") && a.length >= 4) {
                if (!getConfig().isConfigurationSection("npcs." + key(name))) { msg(sender, "NPC не найден."); return true; }
                getConfig().set("npcs." + key(name) + ".skin", a[3]); saveConfig();
                msg(sender, "Ник скина §b" + a[3] + " §fсохранён. Для отображения скина нужна поддержка player-NPC; обычный NPC пока остаётся жителем.");
                return true;
            }
            if (action.equals("edit") && sender instanceof Player p) { openNpcEditor(p, name); return true; }
        }
        msg(sender, "Команда не найдена. Используй /mw.");
        return true;
    }

    private Material glassMaterial(String color) {
        return switch (color.toLowerCase(Locale.ROOT)) {
            case "white" -> Material.WHITE_STAINED_GLASS; case "orange" -> Material.ORANGE_STAINED_GLASS;
            case "magenta" -> Material.MAGENTA_STAINED_GLASS; case "light_blue", "lightblue" -> Material.LIGHT_BLUE_STAINED_GLASS;
            case "yellow" -> Material.YELLOW_STAINED_GLASS; case "lime" -> Material.LIME_STAINED_GLASS;
            case "pink" -> Material.PINK_STAINED_GLASS; case "gray", "grey" -> Material.GRAY_STAINED_GLASS;
            case "light_gray", "lightgray" -> Material.LIGHT_GRAY_STAINED_GLASS; case "cyan" -> Material.CYAN_STAINED_GLASS;
            case "purple" -> Material.PURPLE_STAINED_GLASS; case "blue" -> Material.BLUE_STAINED_GLASS;
            case "brown" -> Material.BROWN_STAINED_GLASS; case "green" -> Material.GREEN_STAINED_GLASS;
            case "red" -> Material.RED_STAINED_GLASS; case "black" -> Material.BLACK_STAINED_GLASS;
            default -> null;
        };
    }

    @EventHandler public void onGlassPlace(BlockPlaceEvent e) {
        ItemMeta meta = e.getItemInHand().getItemMeta();
        if (meta == null) return;
        String world = meta.getPersistentDataContainer().get(glassKey, PersistentDataType.STRING);
        if (world == null) return;
        if (Bukkit.getWorld(world) == null) { e.setCancelled(true); msg(e.getPlayer(), "Мир назначения не загружен."); return; }
        String id = locId(e.getBlockPlaced().getLocation());
        getConfig().set("glass." + id + ".world", world);
        getConfig().set("glass." + id + ".material", e.getBlockPlaced().getType().name());
        saveConfig();
        msg(e.getPlayer(), "Телепорт-стекло установлено: §b" + world);
    }

    @EventHandler public void onMove(PlayerMoveEvent e) {
        if (e.getTo() == null || (e.getFrom().getBlockX()==e.getTo().getBlockX() && e.getFrom().getBlockY()==e.getTo().getBlockY() && e.getFrom().getBlockZ()==e.getTo().getBlockZ())) return;
        Player p=e.getPlayer();
        BoundingBox box=p.getBoundingBox();
        int minX=box.getMin().getBlockX(), maxX=box.getMax().getBlockX();
        int minY=box.getMin().getBlockY(), maxY=box.getMax().getBlockY();
        int minZ=box.getMin().getBlockZ(), maxZ=box.getMax().getBlockZ();
        for(int x=minX;x<=maxX;x++) for(int y=minY;y<=maxY;y++) for(int z=minZ;z<=maxZ;z++) {
            Block b=p.getWorld().getBlockAt(x,y,z);
            String dest=getConfig().getString("glass."+locId(b.getLocation())+".world");
            if(dest!=null) { teleport(p,dest); return; }
        }
    }

    @EventHandler public void onBreak(org.bukkit.event.block.BlockBreakEvent e) {
        String path="glass."+locId(e.getBlock().getLocation());
        if(getConfig().contains(path)) { getConfig().set(path,null); saveConfig(); }
    }

    private String locId(Location l) { return l.getWorld().getName()+","+l.getBlockX()+","+l.getBlockY()+","+l.getBlockZ(); }
    private void teleport(Player p,String worldName) {
        long now=System.currentTimeMillis(); Long last=cooldown.get(p.getUniqueId().toString());
        if(last!=null && now-last<1500) return;
        World w=Bukkit.getWorld(worldName);
        if(w==null) { msg(p,"Мир §c"+worldName+" §fне загружен."); return; }
        cooldown.put(p.getUniqueId().toString(),now);
        Location spawn=w.getSpawnLocation().clone().add(0.5,0,0.5);
        p.teleport(spawn); p.playSound(p.getLocation(),Sound.ENTITY_ENDERMAN_TELEPORT,0.8f,1.2f);
        msg(p,"Телепортация в §b"+worldName);
    }

    private void openGlassMenu(Player p) {
        Inventory inv=Bukkit.createInventory(null,54,"§8Телепорт-стёкла");
        ConfigurationSection sec=getConfig().getConfigurationSection("glass");
        int slot=0;
        if(sec!=null) for(String id:sec.getKeys(false)) {
            String path="glass."+id; String world=getConfig().getString(path+".world","?");
            Material mat=Material.matchMaterial(getConfig().getString(path+".material","GREEN_STAINED_GLASS"));
            if(mat==null) mat=Material.GREEN_STAINED_GLASS;
            ItemStack it=new ItemStack(mat); ItemMeta im=it.getItemMeta();
            im.setDisplayName("§b"+world); im.setLore(List.of("§7Место: §f"+id,"§eНажми, чтобы посмотреть мир"));
            it.setItemMeta(im); if(slot<54) inv.setItem(slot++,it);
        }
        if(slot==0) inv.setItem(22, named(Material.BARRIER,"§cСтёкол пока нет",List.of("§7Создай: /mw createglass <мир> green")));
        p.openInventory(inv);
    }

    private ItemStack named(Material m,String title,List<String> lore) {
        ItemStack it=new ItemStack(m); ItemMeta im=it.getItemMeta(); im.setDisplayName(title); im.setLore(lore); it.setItemMeta(im); return it;
    }

    private void createNpc(Player p,String name) {
        if(name.isBlank()) return;
        String id=key(name);
        if(getConfig().contains("npcs."+id)) { msg(p,"NPC с таким именем уже есть."); return; }
        Villager v=p.getWorld().spawn(p.getLocation(),Villager.class);
        v.setCustomName("§b"+name); v.setCustomNameVisible(true); v.setAI(false); v.setInvulnerable(true); v.setPersistent(true);
        v.getPersistentDataContainer().set(npcKey,PersistentDataType.STRING,id);
        npcs.put(id,v.getUniqueId());
        String path="npcs."+id;
        getConfig().set(path+".name",name); getConfig().set(path+".world",p.getWorld().getName());
        getConfig().set(path+".x",p.getLocation().getX()); getConfig().set(path+".y",p.getLocation().getY()); getConfig().set(path+".z",p.getLocation().getZ());
        getConfig().set(path+".yaw",p.getLocation().getYaw()); getConfig().set(path+".pitch",p.getLocation().getPitch());
        getConfig().set(path+".icon","EMERALD_BLOCK"); saveConfig();
        msg(p,"NPC §b"+name+" §fсоздан. ПКМ по нему для меню.");
    }

    private void loadNpcs() {
        ConfigurationSection sec=getConfig().getConfigurationSection("npcs"); if(sec==null) return;
        for(String id:sec.getKeys(false)) {
            String path="npcs."+id, world=getConfig().getString(path+".world");
            World w=Bukkit.getWorld(world); if(w==null) continue;
            Location l=new Location(w,getConfig().getDouble(path+".x"),getConfig().getDouble(path+".y"),getConfig().getDouble(path+".z"),
                    (float)getConfig().getDouble(path+".yaw"),(float)getConfig().getDouble(path+".pitch"));
            Villager v=w.spawn(l,Villager.class); v.setCustomName("§b"+getConfig().getString(path+".name",id)); v.setCustomNameVisible(true);
            v.setAI(false); v.setInvulnerable(true); v.setPersistent(true); v.getPersistentDataContainer().set(npcKey,PersistentDataType.STRING,id);
            npcs.put(id,v.getUniqueId());
        }
    }

    @EventHandler public void onNpcClick(PlayerInteractEntityEvent e) {
        if(!(e.getRightClicked() instanceof Villager v)) return;
        String id=v.getPersistentDataContainer().get(npcKey,PersistentDataType.STRING);
        if(id==null) return;
        e.setCancelled(true); openNpcMenu(e.getPlayer(),id);
    }
    @EventHandler public void onNpcDamage(EntityDamageEvent e) {
        if(e.getEntity() instanceof Villager v && v.getPersistentDataContainer().has(npcKey,PersistentDataType.STRING)) e.setCancelled(true);
    }

    private void openNpcMenu(Player p,String id) {
        String path="npcs."+id, world=getConfig().getString(path+".destination");
        if(world==null) world="не выбран";
        Material icon=Material.matchMaterial(getConfig().getString(path+".icon","EMERALD_BLOCK"));
        if(icon==null || !icon.isItem()) icon=Material.EMERALD_BLOCK;
        Inventory inv=Bukkit.createInventory(null,27,"§8Портал: "+getConfig().getString(path+".name",id));
        inv.setItem(13,named(icon,"§bЗайти на §f"+world,List.of("§7Нажми, чтобы переместиться.")));
        p.openInventory(inv);
    }

    private void openNpcEditor(Player p,String name) {
        String id=key(name); if(!getConfig().contains("npcs."+id)) { msg(p,"NPC не найден."); return; }
        Inventory inv=Bukkit.createInventory(null,27,"§8Редактор NPC: "+name);
        Material icon=Material.matchMaterial(getConfig().getString("npcs."+id+".icon","EMERALD_BLOCK"));
        if(icon==null || !icon.isItem()) icon=Material.EMERALD_BLOCK;
        inv.setItem(11,named(icon,"§bИконка портала",List.of("§7Возьми любой блок в руку,", "§7затем нажми сюда, чтобы сохранить его.")));
        inv.setItem(15,named(Material.COMPASS,"§aВыбрать мир",List.of("§7Откроется список созданных миров.")));
        p.openInventory(inv);
    }

    private void openWorldPicker(Player p,String id) {
        Inventory inv=Bukkit.createInventory(null,54,"§8Мир для NPC:"+id);
        int slot=0;
        for(World w:Bukkit.getWorlds()) {
            if(slot>=54) break;
            inv.setItem(slot++,named(Material.GRASS_BLOCK,"§b"+w.getName(),List.of("§7Нажми, чтобы назначить мир.")));
        }
        p.openInventory(inv);
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p)) return;
        String title=e.getView().getTitle();
        if(title.equals("§8Телепорт-стёкла")) { e.setCancelled(true); return; }
        if(title.startsWith("§8Редактор NPC:")) {
            e.setCancelled(true); String name=title.substring("§8Редактор NPC:".length()); String id=key(name);
            if(e.getRawSlot()==11) {
                ItemStack hand=p.getInventory().getItemInMainHand();
                if(hand.getType().isBlock() && hand.getType()!=Material.AIR) { getConfig().set("npcs."+id+".icon",hand.getType().name()); saveConfig(); msg(p,"Иконка сохранена: "+hand.getType()); openNpcEditor(p,name); }
                else msg(p,"Возьми нужный блок в главную руку и нажми на иконку.");
            } else if(e.getRawSlot()==15) openWorldPicker(p,id);
            return;
        }
        if(title.startsWith("§8Мир для NPC:")) {
            e.setCancelled(true); if(e.getCurrentItem()==null || !e.getCurrentItem().hasItemMeta()) return;
            String id=title.substring("§8Мир для NPC:".length());
            String world=ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
            if(Bukkit.getWorld(world)!=null) { getConfig().set("npcs."+id+".destination",world); saveConfig(); msg(p,"Мир §b"+world+" §fназначен для NPC."); p.closeInventory(); }
            return;
        }
        if(title.startsWith("§8Портал:")) {
            e.setCancelled(true); if(e.getRawSlot()!=13) return;
            String name=title.substring("§8Портал:".length()); String id=key(name);
            String dest=getConfig().getString("npcs."+id+".destination");
            if(dest!=null) teleport(p,dest); else msg(p,"Администратор ещё не выбрал мир для этого NPC.");
        }
    }

    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args) {
        if(args.length==1) return Arrays.asList("createworld","createglass","glass","createnps","nps");
        if(args.length==3 && args[0].equalsIgnoreCase("createglass")) return Arrays.asList("green","red","blue","purple","white","yellow");
        if(args.length==3 && args[0].equalsIgnoreCase("nps")) return Arrays.asList("skin","edit");
        return Collections.emptyList();
    }
}