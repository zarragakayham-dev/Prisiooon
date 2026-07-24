package com.custompickaxe.enchants;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.FormulaUtil;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * TokenHammer — gives the player a random token amount on activation.
 *
 * The amount is a random integer between {@code min-tokens} and
 * {@code max-tokens} (inclusive), both evaluated as formula strings against
 * the player's current enchantment level. When it activates, a chat message
 * is sent to the player reporting the tokens gained.
 */
public class TokenHammer extends CustomEnchant {
    public TokenHammer() {
        super("TokenHammer");
    }

    @Override
    public int onActivate(Player player, Block block, int level) {
        long toGive = computeTokensForLevel(level);
        CustomPickaxe plugin = CustomPickaxe.getInstance();
        if (toGive > 0) {
            plugin.getTokenManager().addTokens(player.getUniqueId(), toGive);
            plugin.getSummaryManager().recordTokens(player.getUniqueId(), toGive);
        }
        plugin.getSummaryManager().recordProc(player.getUniqueId(), getRawName());
        sendActivationMessage(player, toGive);
        // TokenHammer does not break additional blocks itself.
        return 0;
    }

    /**
     * Compute the random token reward for a single activation at the given
     * enchantment level. Exposed so other enchants (e.g. JackHammer layer
     * breaks) can reuse the exact same reward math without duplicating logic.
     */
    public long computeTokensForLevel(int level) {
        // Evaluate min/max formulas with the player's current level.
        double minRaw = FormulaUtil.evaluate(getMinTokens(), level, 0);
        double maxRaw = FormulaUtil.evaluate(getMaxTokens(), level, 0);

        long min = (long) Math.floor(minRaw);
        long max = (long) Math.floor(maxRaw);

        // Guard against inverted / negative ranges.
        if (max < min) {
            long tmp = min; min = max; max = tmp;
        }
        if (min < 0) min = 0;
        if (max < 0) max = 0;

        if (min >= max) return min;
        return ThreadLocalRandom.current().nextLong(min, max + 1);
    }

    /**
     * Award a single lump-sum of tokens (sum of `blockCount` independent
     * TokenHammer rolls) to the given player. Used by JackHammer when
     * `tokenhammer-count: true` so a full layer break is one transaction.
     */
    public long awardForBlocks(Player player, int level, int blockCount) {
        if (blockCount <= 0) return 0;
        long total = 0;
        for (int i = 0; i < blockCount; i++) {
            total += computeTokensForLevel(level);
        }
        if (total > 0) {
            CustomPickaxe plugin = CustomPickaxe.getInstance();
            plugin.getTokenManager().addTokens(player.getUniqueId(), total);
            plugin.getSummaryManager().recordTokens(player.getUniqueId(), total);
        }
        CustomPickaxe.getInstance().getSummaryManager().recordProc(player.getUniqueId(), getRawName());
        sendActivationMessage(player, total);
        return total;
    }

    private void sendActivationMessage(Player player, long toGive) {
        // Suppress when the Whisperer zombie is mining.
        if (CustomEnchant.isSuppressMessages()) return;
        // Suppress when the player has toggled this enchant's proc message OFF.
        if (isToggleProcMessageEnabled()) {
            com.custompickaxe.data.PlayerData pd = CustomPickaxe.getInstance()
                    .getPlayerDataManager().getOrLoad(player.getUniqueId());
            if (!pd.isProcMessageEnabled(getRawName())) return;
        }
        List<String> messages = getMessage("activated");
        if (!messages.isEmpty()) {
            for (String line : messages) {
                player.sendMessage(ColorUtil.color(line.replace("%tokens_gained%", String.valueOf(toGive))));
            }
        }
    }
}
