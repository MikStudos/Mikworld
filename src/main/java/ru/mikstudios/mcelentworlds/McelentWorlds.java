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
    private NamespacedKey glassKey, npcKey, buttonKey;
    private final Map<String, UUID> npcs = new HashMap<>();
    private final Map<String, Long> cooldown = new HashMap<>();
    private final Map<UUID, ChatPrompt> chatPrompts = new HashMap<>();

    private static final class ChatPrompt {
        String step, npcId, buttonId, name, command;
        Material icon;
        ChatPrompt(String step, String npcId) { this.step = step; this.npcId = npcId; }
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        glassKey = new NamespacedKey(this, "mw_glass_world");
        npcKey = new NamespacedKey(this, "mw_npc_name");
        buttonKey = new NamespacedKey(this, "mw_button_id");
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

    // При входе игрока отправляем в lobby.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        Bukkit.getScheduler().runTask(this, () -> teleport(player, "lobby"));
    }

    // После смерти точка возрождения игрока — мир spawn.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        World world = getOrLoadWorld("spawn");
        if (world == null) {
            getLogger().warning("Мир spawn не найден. Игрок возродится в стандартном месте.");
            return;
        }
        e.setRespawnLocation(world.getSpawnLocation().clone().add(0.5, 0, 0.5));
    }

    private World getOrLoadWorld(String name) {
        World world = Bukkit.getWorld(name);
        if (world != null) return world;
        File folder = new File(Bukkit.getWorldContainer(), name);
        if (!folder.exists() || !new File(folder, "level.dat").exists()) return null;
        return Bukkit.createWorld(new WorldCreator(name));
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
        String path = "npcs." + id;
        int size = getConfig().getInt(path + ".menu-size", 27);
        if (size != 27 && size != 54) size = 27;
        String npcName = getConfig().getString(path + ".name", id);
        Inventory inv = Bukkit.createInventory(null, size, "§8NPCMENU:" + id);
        ConfigurationSection buttons = getConfig().getConfigurationSection(path + ".buttons");
        int count = 0;
        if (buttons != null) {
            for (String buttonId : buttons.getKeys(false)) {
                String bp = path + ".buttons." + buttonId;
                int slot = getConfig().getInt(bp + ".slot", -1);
                Material material = Material.matchMaterial(getConfig().getString(bp + ".material", "STONE"));
                if (slot < 0 || slot >= size || material == null || !material.isItem()) continue;
                ItemStack item = named(material, getConfig().getString(bp + ".name", buttonId),
                        List.of("§7Нажми, чтобы выполнить действие."));
                ItemMeta meta = item.getItemMeta();
                meta.getPersistentDataContainer().set(buttonKey, PersistentDataType.STRING, buttonId);
                item.setItemMeta(meta);
                inv.setItem(slot, item);
                count++;
            }
        }
        if (count == 0) {
            Material icon = Material.matchMaterial(getConfig().getString(path + ".icon", "EMERALD_BLOCK"));
            if (icon == null || !icon.isItem()) icon = Material.EMERALD_BLOCK;
            String destination = getConfig().getString(path + ".destination", "не выбран");
            inv.setItem(size / 2, named(icon, "§bЗайти на §f" + destination,
                    List.of("§7NPC: §f" + npcName, "§eНажми, чтобы переместиться.")));
        }
        p.openInventory(inv);
    }

    private void openNpcEditor(Player p,String name) {
        String id = key(name);
        if (!getConfig().contains("npcs." + id)) { msg(p, "NPC не найден."); return; }
        Inventory inv = Bukkit.createInventory(null, 27, "§8Редактор NPC:" + id);
        Material icon = Material.matchMaterial(getConfig().getString("npcs." + id + ".icon", "EMERALD_BLOCK"));
        if (icon == null || !icon.isItem()) icon = Material.EMERALD_BLOCK;
        inv.setItem(10, named(icon, "§bИконка NPC", List.of("§7Возьми предмет или блок в руку,", "§7нажми сюда для сохранения.")));
        int size = getConfig().getInt("npcs." + id + ".menu-size", 27);
        inv.setItem(12, named(Material.CHEST, "§dРазмер меню: " + (size == 54 ? "§aБольшое" : "§eМаленькое"),
                List.of("§7Нажми и напиши в чат:", "§fбольшое §7или §fмаленькое")));
        inv.setItem(14, named(Material.LIME_DYE, "§aСоздать кнопку", List.of("§7Иконка берётся из твоей руки.", "§7Дальше укажешь название, команду и слот.")));
        inv.setItem(16, named(Material.COMPARATOR, "§eУправление кнопками", List.of("§7Перемещение и удаление кнопок.")));
        inv.setItem(22, named(Material.ENDER_EYE, "§bПредпросмотр меню", List.of("§7Открыть меню так, как его увидят игроки.")));
        p.openInventory(inv);
    }

    private void openButtonManager(Player p, String npcId) {
        int size = getConfig().getInt("npcs." + npcId + ".menu-size", 27);
        Inventory inv = Bukkit.createInventory(null, 54, "§8Кнопки NPC:" + npcId);
        ConfigurationSection sec = getConfig().getConfigurationSection("npcs." + npcId + ".buttons");
        int slot = 0;
        if (sec != null) {
            for (String buttonId : sec.getKeys(false)) {
                if (slot >= 54) break;
                String bp = "npcs." + npcId + ".buttons." + buttonId;
                Material mat = Material.matchMaterial(getConfig().getString(bp + ".material", "STONE"));
                if (mat == null || !mat.isItem()) mat = Material.STONE;
                ItemStack item = named(mat, getConfig().getString(bp + ".name", buttonId),
                        List.of("§7Слот: §f" + getConfig().getInt(bp + ".slot", 0),
                                "§aЛКМ — переместить", "§cПКМ — удалить"));
                ItemMeta meta = item.getItemMeta();
                meta.getPersistentDataContainer().set(buttonKey, PersistentDataType.STRING, buttonId);
                item.setItemMeta(meta);
                inv.setItem(slot++, item);
            }
        }
        if (slot == 0) inv.setItem(22, named(Material.BARRIER, "§cКнопок пока нет", List.of("§7Создай кнопку в редакторе NPC.")));
        p.openInventory(inv);
    }

    private void beginAddButton(Player p, String npcId) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR || !hand.getType().isItem()) {
            msg(p, "Возьми предмет для иконки в главную руку.");
            return;
        }
        ChatPrompt prompt = new ChatPrompt("add_name", npcId);
        prompt.icon = hand.getType();
        chatPrompts.put(p.getUniqueId(), prompt);
        p.closeInventory();
        msg(p, "Напиши в чат название новой кнопки. Для отмены напиши отмена.");
    }

    @EventHandler public void onPromptChat(AsyncPlayerChatEvent e) {
        ChatPrompt prompt = chatPrompts.get(e.getPlayer().getUniqueId());
        if (prompt == null) return;
        e.setCancelled(true);
        String answer = e.getMessage().trim();
        Bukkit.getScheduler().runTask(this, () -> handlePrompt(e.getPlayer(), prompt, answer));
    }

    private void handlePrompt(Player p, ChatPrompt prompt, String answer) {
        if (chatPrompts.get(p.getUniqueId()) != prompt) return;
        if (answer.equalsIgnoreCase("отмена") || answer.equalsIgnoreCase("cancel")) {
            chatPrompts.remove(p.getUniqueId());
            msg(p, "Настройка отменена.");
            openNpcEditor(p, getConfig().getString("npcs." + prompt.npcId + ".name", prompt.npcId));
            return;
        }
        String base = "npcs." + prompt.npcId;
        if (prompt.step.equals("menu_size")) {
            if (answer.equalsIgnoreCase("большое") || answer.equalsIgnoreCase("large")) {
                getConfig().set(base + ".menu-size", 54);
            } else if (answer.equalsIgnoreCase("маленькое") || answer.equalsIgnoreCase("маленький") || answer.equalsIgnoreCase("small")) {
                getConfig().set(base + ".menu-size", 27);
            } else {
                msg(p, "Напиши «большое» или «маленькое».");
                return;
            }
            saveConfig(); chatPrompts.remove(p.getUniqueId());
            msg(p, "Размер меню сохранён.");
            openNpcEditor(p, getConfig().getString(base + ".name", prompt.npcId));
            return;
        }
        if (prompt.step.equals("add_name")) {
            if (answer.isBlank() || answer.length() > 32) { msg(p, "Название должно быть от 1 до 32 символов."); return; }
            prompt.name = answer;
            prompt.step = "add_command";
            msg(p, "Теперь напиши команду без / (например: warp spawn). Для отмены — отмена.");
            return;
        }
        if (prompt.step.equals("add_command")) {
            if (answer.isBlank() || answer.length() > 160) { msg(p, "Команда должна быть от 1 до 160 символов."); return; }
            prompt.command = answer.startsWith("/") ? answer.substring(1) : answer;
            prompt.step = "add_slot";
            int size = getConfig().getInt(base + ".menu-size", 27);
            msg(p, "Напиши номер слота от 0 до " + (size - 1) + ".");
            return;
        }
        if (prompt.step.equals("add_slot") || prompt.step.equals("move_slot")) {
            int size = getConfig().getInt(base + ".menu-size", 27);
            int slot;
            try { slot = Integer.parseInt(answer); }
            catch (NumberFormatException ex) { msg(p, "Нужно написать номер слота числом."); return; }
            if (slot < 0 || slot >= size) { msg(p, "Для этого меню допустимы слоты от 0 до " + (size - 1) + "."); return; }
            if (prompt.step.equals("add_slot")) {
                String buttonId = key(prompt.name).replace(' ', '_').replaceAll("[^a-z0-9_]", "");
                if (buttonId.isBlank()) buttonId = "button";
                String root = base + ".buttons." + buttonId;
                int suffix = 2;
                while (getConfig().contains(root)) root = base + ".buttons." + buttonId + "_" + suffix++;
                getConfig().set(root + ".name", prompt.name);
                getConfig().set(root + ".command", prompt.command);
                getConfig().set(root + ".material", prompt.icon.name());
                getConfig().set(root + ".slot", slot);
                msg(p, "Кнопка «" + prompt.name + "» создана.");
            } else {
                getConfig().set(base + ".buttons." + prompt.buttonId + ".slot", slot);
                msg(p, "Положение кнопки изменено на слот " + slot + ".");
            }
            saveConfig(); chatPrompts.remove(p.getUniqueId());
            openNpcEditor(p, getConfig().getString(base + ".name", prompt.npcId));
        }
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();

        if (title.equals("§8Телепорт-стёкла")) { e.setCancelled(true); return; }

        if (title.startsWith("§8Редактор NPC:")) {
            e.setCancelled(true);
            String id = title.substring("§8Редактор NPC:".length());
            if (e.getRawSlot() == 10) {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand != null && hand.getType() != Material.AIR && hand.getType().isItem()) {
                    getConfig().set("npcs." + id + ".icon", hand.getType().name());
                    saveConfig(); msg(p, "Иконка NPC сохранена: " + hand.getType());
                    openNpcEditor(p, getConfig().getString("npcs." + id + ".name", id));
                } else msg(p, "Возьми предмет или блок в главную руку.");
            } else if (e.getRawSlot() == 12) {
                ChatPrompt prompt = new ChatPrompt("menu_size", id);
                chatPrompts.put(p.getUniqueId(), prompt);
                p.closeInventory();
                msg(p, "Напиши «большое» или «маленькое» в чат. Для отмены — отмена.");
            } else if (e.getRawSlot() == 14) {
                beginAddButton(p, id);
            } else if (e.getRawSlot() == 16) {
                Bukkit.getScheduler().runTask(this, () -> openButtonManager(p, id));
            } else if (e.getRawSlot() == 22) {
                Bukkit.getScheduler().runTask(this, () -> openNpcMenu(p, id));
            }
            return;
        }

        if (title.startsWith("§8Кнопки NPC:")) {
            e.setCancelled(true);
            String id = title.substring("§8Кнопки NPC:".length());
            ItemStack current = e.getCurrentItem();
            if (current == null || !current.hasItemMeta()) return;
            String buttonId = current.getItemMeta().getPersistentDataContainer().get(buttonKey, PersistentDataType.STRING);
            if (buttonId == null) return;
            if (e.isRightClick()) {
                getConfig().set("npcs." + id + ".buttons." + buttonId, null);
                saveConfig(); msg(p, "Кнопка удалена.");
                Bukkit.getScheduler().runTask(this, () -> openButtonManager(p, id));
            } else if (e.isLeftClick()) {
                ChatPrompt prompt = new ChatPrompt("move_slot", id);
                prompt.buttonId = buttonId;
                chatPrompts.put(p.getUniqueId(), prompt);
                p.closeInventory();
                msg(p, "Напиши новый номер слота от 0 до " + (getConfig().getInt("npcs." + id + ".menu-size", 27) - 1) + ".");
            }
            return;
        }

        if (title.startsWith("§8NPCMENU:")) {
            e.setCancelled(true);
            String id = title.substring("§8NPCMENU:".length());
            ItemStack current = e.getCurrentItem();
            if (current == null || !current.hasItemMeta()) return;
            String buttonId = current.getItemMeta().getPersistentDataContainer().get(buttonKey, PersistentDataType.STRING);
            if (buttonId != null) {
                String command = getConfig().getString("npcs." + id + ".buttons." + buttonId + ".command", "");
                if (!command.isBlank()) {
                    String rendered = command.replace("%player%", p.getName());
                    if (rendered.toLowerCase(Locale.ROOT).startsWith("player:")) {
                        p.performCommand(rendered.substring(7).trim());
                    } else {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), rendered);
                    }
                }
            } else if (e.getRawSlot() == getConfig().getInt("npcs." + id + ".menu-size", 27) / 2) {
                String dest = getConfig().getString("npcs." + id + ".destination");
                if (dest != null) teleport(p, dest);
                else msg(p, "Администратор ещё не выбрал мир для этого NPC.");
            }
            return;
        }

        if (title.startsWith("§8Мир для NPC:")) {
            e.setCancelled(true);
            if (e.getCurrentItem() == null || !e.getCurrentItem().hasItemMeta()) return;
            String id = title.substring("§8Мир для NPC:".length());
            String world = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
            if (Bukkit.getWorld(world) != null) {
                getConfig().set("npcs." + id + ".destination", world);
                saveConfig(); msg(p, "Мир §b" + world + " §fназначен для NPC.");
                p.closeInventory();
            }
        }
    }

    @EventHandler public void onMenuDrag(InventoryDragEvent e) {
        String title = e.getView().getTitle();
        if (title.startsWith("§8Редактор NPC:") || title.startsWith("§8Кнопки NPC:")
                || title.startsWith("§8NPCMENU:") || title.startsWith("§8Мир для NPC:")
                || title.equals("§8Телепорт-стёкла")) e.setCancelled(true);
    }

    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args) {
        if(args.length==1) return Arrays.asList("createworld","createglass","glass","createnps","nps");
        if(args.length==3 && args[0].equalsIgnoreCase("createglass")) return Arrays.asList("green","red","blue","purple","white","yellow");
        if(args.length==3 && args[0].equalsIgnoreCase("nps")) return Arrays.asList("skin","edit");
        return Collections.emptyList();
    }
}