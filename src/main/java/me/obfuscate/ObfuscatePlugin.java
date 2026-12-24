package me.obfuscate;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ObfuscatePlugin extends JavaPlugin implements Listener {
    private static final String TEAM = "obfuscated";
    private final Map<UUID, TextDisplay> tags = new HashMap<>();
    private final Map<UUID, String> oldTeams = new HashMap<>();
    private NamespacedKey key;

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "enabled");
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getOnlinePlayers().stream().filter(this::isOn).forEach(this::apply);
        // keeps the floating name attached after death, teleports, etc.
        Bukkit.getScheduler().runTaskTimer(this,
                () -> Bukkit.getOnlinePlayers().stream().filter(this::isOn).forEach(this::updateTag), 10L, 10L);
    }

    @Override
    public void onDisable() {
        Bukkit.getOnlinePlayers().stream().filter(this::isOn).forEach(this::clear);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (isOn(player)) {
            player.getPersistentDataContainer().remove(key);
            clear(player);
            player.sendMessage(Component.text("Your name is back to normal.", NamedTextColor.GREEN));
        } else {
            player.getPersistentDataContainer().set(key, PersistentDataType.BOOLEAN, true);
            apply(player);
            player.sendMessage(Component.text("Your name is now obfuscated.", NamedTextColor.LIGHT_PURPLE));
        }
        return true;
    }

    private boolean isOn(Player player) {
        return player.getPersistentDataContainer().has(key);
    }

    private Component scrambled(Player player) {
        return Component.text(player.getName()).decorate(TextDecoration.OBFUSCATED);
    }

    private void apply(Player player) {
        player.displayName(scrambled(player));   // chat and death messages
        player.playerListName(scrambled(player)); // tab list

        // hide the normal nametag
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(TEAM);
        if (team == null) team = board.registerNewTeam(TEAM);
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        Team old = board.getEntryTeam(player.getName());
        if (old != null && !old.getName().equals(TEAM)) oldTeams.put(player.getUniqueId(), old.getName());
        team.addEntry(player.getName());

        updateTag(player);
    }

    private void clear(Player player) {
        player.displayName(null);
        player.playerListName(null);
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(TEAM);
        if (team != null) team.removeEntry(player.getName());
        String old = oldTeams.remove(player.getUniqueId());
        if (old != null && board.getTeam(old) != null) board.getTeam(old).addEntry(player.getName());
        removeTag(player);
    }

    private void updateTag(Player player) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR
                || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            removeTag(player);
            return;
        }
        TextDisplay tag = tags.get(player.getUniqueId());
        if (tag != null && tag.isValid() && player.getPassengers().contains(tag)) return;
        removeTag(player);
        tag = player.getWorld().spawn(player.getLocation(), TextDisplay.class, display -> {
            display.text(scrambled(player));
            display.setBillboard(Display.Billboard.CENTER);
            display.setPersistent(false);
            display.setTransformation(new Transformation(new Vector3f(0, 0.3f, 0),
                    new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
        });
        player.hideEntity(this, tag); // don't block your own view
        player.addPassenger(tag);
        tags.put(player.getUniqueId(), tag);
    }

    private void removeTag(Player player) {
        TextDisplay tag = tags.remove(player.getUniqueId());
        if (tag != null) tag.remove();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isOn(player)) return;
        apply(player);
        event.joinMessage(Component.translatable("multiplayer.player.joined", scrambled(player))
                .color(NamedTextColor.YELLOW));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (!isOn(player)) return;
        event.quitMessage(Component.translatable("multiplayer.player.left", scrambled(player))
                .color(NamedTextColor.YELLOW));
        clear(player);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        removeTag(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        removeTag(event.getPlayer());
    }
}
