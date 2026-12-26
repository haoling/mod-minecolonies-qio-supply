package com.github.haoling.mcqiosupply;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.inventory.HashedItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * QIO の在庫から、作業台のレシピで品物を作り、結果を QIO に戻す。
 * 作れるのは 1 段階だけ（材料は、QIO にすでにあるものだけを使う）。材料は実際に QIO から減らす。
 */
public final class Crafter {
    private static final Logger LOG = LogManager.getLogger("mcqiosupply");

    private Crafter() {}

    /** wanted と同じ品物を、少なくとも need 個になるよう作って QIO に入れる。作れた個数を返す（0 なら作れなかった）。 */
    public static int craftInto(QIOFrequency freq, Level level, ItemStack wanted, int need) {
        if (need <= 0) {
            return 0;
        }
        for (RecipeHolder<CraftingRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            CraftingRecipe recipe = holder.value();
            if (recipe.isSpecial()) {
                continue;
            }
            ItemStack result = recipe.getResultItem(level.registryAccess());
            if (result.isEmpty() || !ItemStack.isSameItemSameComponents(result, wanted)) {
                continue;
            }
            List<Ingredient> ingredients = new ArrayList<>();
            for (Ingredient ing : recipe.getIngredients()) {
                if (!ing.isEmpty()) {
                    ingredients.add(ing);
                }
            }
            if (ingredients.isEmpty()) {
                continue;
            }
            int crafts = (need + result.getCount() - 1) / result.getCount();
            while (crafts > 0) {
                Map<HashedItem, Integer> plan = plan(freq, ingredients, crafts);
                if (plan != null) {
                    int made = execute(freq, plan, result, crafts);
                    if (made > 0) {
                        LOG.info(
                                "crafted {} x{} from QIO stock (recipe {})",
                                result.getHoverName().getString(),
                                made,
                                holder.id());
                        return made;
                    }
                    break;
                }
                crafts--;
            }
        }
        return 0;
    }

    /** crafts 回分の材料を QIO の在庫から割り当てる。足りなければ null。 */
    private static Map<HashedItem, Integer> plan(
            QIOFrequency freq, List<Ingredient> ingredients, int crafts) {
        Map<HashedItem, Integer> usage = new HashMap<>();
        for (int i = 0; i < crafts; i++) {
            for (Ingredient ing : ingredients) {
                HashedItem picked = null;
                for (ItemStack option : ing.getItems()) {
                    if (option.isEmpty() || option.hasCraftingRemainingItem()) {
                        continue; // バケツなど、使うと何か残る材料は扱わない
                    }
                    HashedItem key = HashedItem.raw(option.copyWithCount(1));
                    if (freq.getStoredByHash(key) - usage.getOrDefault(key, 0) >= 1) {
                        picked = key;
                        break;
                    }
                }
                if (picked == null) {
                    return null;
                }
                usage.merge(picked, 1, Integer::sum);
            }
        }
        return usage;
    }

    private static int execute(
            QIOFrequency freq, Map<HashedItem, Integer> plan, ItemStack result, int crafts) {
        List<ItemStack> removed = new ArrayList<>();
        for (Map.Entry<HashedItem, Integer> e : plan.entrySet()) {
            ItemStack sample = e.getKey().getInternalStack();
            int left = e.getValue();
            while (left > 0) {
                int chunk = Math.min(left, sample.getMaxStackSize());
                ItemStack got = freq.removeItem(sample, chunk);
                if (got.isEmpty()) {
                    break;
                }
                removed.add(got);
                left -= got.getCount();
            }
            if (left > 0) {
                // 途中で足りなくなった。取り出した分を戻して、あきらめる。
                for (ItemStack back : removed) {
                    freq.addItem(back);
                }
                LOG.warn("クラフトの材料が途中で足りなくなったため、取り消した");
                return 0;
            }
        }
        ItemStack output = result.copyWithCount(crafts * result.getCount());
        int total = output.getCount();
        while (!output.isEmpty()) {
            int chunk = Math.min(output.getCount(), output.getMaxStackSize());
            ItemStack rest = freq.addItem(output.copyWithCount(chunk));
            int left = rest == null ? 0 : rest.getCount();
            output.shrink(chunk);
            if (left > 0) {
                LOG.warn("QIO がいっぱいで、{} 個が入らなかった: {}", left, output.getHoverName().getString());
                total -= left;
                break;
            }
        }
        return total;
    }
}
