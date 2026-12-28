package be.isach.ultracosmetics.command.subcommands;

import be.isach.ultracosmetics.UltraCosmetics;
import be.isach.ultracosmetics.command.SubCommand;
import be.isach.ultracosmetics.config.MessageManager;
import be.isach.ultracosmetics.treasurechests.TreasureRandomizer;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class SubCommandReward extends SubCommand {

    public SubCommandReward(UltraCosmetics ultraCosmetics) {
        super("reward", "Gives reward(s) as if a treasure chest was used", "[amount] [player]", ultraCosmetics);
    }

    @Override
    protected void onExeAnyone(CommandSender sender, String[] args) {
        if (args.length < 3 && !(sender instanceof Player)) {
            MessageManager.send(sender, "Must-Specify-Player");
            return;
        }
        List<Player> targets = new ArrayList<>();
        int n = 1;
        if (args.length > 1) {
            try {
                n = Integer.parseInt(args[1]);
                if (n < 1) {
                    n = 1;
                }
            } catch (NumberFormatException e) {
                MessageManager.send(sender, "Invalid-Number", Placeholder.unparsed("value", args[1]));
                return;
            }
        }
        if (args.length < 3) {
            targets.add((Player) sender);
        } else if (args[2].equals("*")) {
            targets.addAll(Bukkit.getOnlinePlayers());
        } else {
            Player target = Bukkit.getPlayer(args[2]);
            if (target == null) {
                MessageManager.send(sender, "Invalid-Player");
                return;
            }
            targets.add(target);
        }
        for (Player target : targets) {
            TreasureRandomizer tr = new TreasureRandomizer(target, target.getLocation().subtract(1, 0, 1), true);
            for (int i = 0; i < n; i++) {
                tr.giveRandomThing(null, false);
            }
        }
    }

}
