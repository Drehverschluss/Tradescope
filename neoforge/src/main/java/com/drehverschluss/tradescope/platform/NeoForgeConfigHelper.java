package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.platform.services.IConfigHelper;
import com.drehverschluss.tradescope.server.ClaimRule;
import java.util.List;
import javax.annotation.Nullable;

public class NeoForgeConfigHelper implements IConfigHelper {
    /** What was in the file when the world started. NeoForge keeps such values as well, but only from the first time somebody asks, and it forgets them before the server has stopped. */
    private record Start(Preset preset, boolean coins) {
        private static Start now() {
            Preset preset = ServerConfig.PRESET.getRaw();
            return new Start(preset, ServerConfig.CURRENCY.getRaw().hasCoins(preset));
        }
    }

    @Nullable
    private volatile Start start;

    private Start start() {
        Start start = this.start;
        return start == null ? Start.now() : start;
    }

    private Preset preset() {
        return start().preset;
    }

    @Override
    public void worldStarts() {
        start = Start.now();
    }

    @Override
    public void worldStopped() {
        start = null;
    }

    @Override
    public boolean usesCoins() {
        return start().coins;
    }

    @Override
    public boolean usesCoinsNext() {
        return Start.now().coins;
    }

    @Override
    public boolean presetChangesNext() {
        return Start.now().preset != preset();
    }

    @Override
    public int purseLimit() {
        return ServerConfig.PURSE_LIMIT.get();
    }

    @Override
    public int purseLossOnDeath() {
        return ServerConfig.PURSE_LOSS.get();
    }

    @Override
    public boolean buysFoundItems() {
        return ServerConfig.BUY_FOUND_ITEMS.get().isOn(preset());
    }

    @Override
    public boolean limitsTrades() {
        return ServerConfig.DAILY_LIMIT.get().isOn(preset());
    }

    @Override
    public double buyPerDay() {
        return ServerConfig.BUY_PER_DAY.get();
    }

    @Override
    public double sellPerDay() {
        return ServerConfig.SELL_PER_DAY.get();
    }

    @Override
    public int awakeTicks() {
        return ServerConfig.AWAKE_TICKS.get();
    }

    @Override
    public int villageRadius() {
        return ServerConfig.VILLAGE_RADIUS.get();
    }

    @Override
    public boolean hasFunds() {
        return ServerConfig.FUNDS.get().isOn(preset());
    }

    @Override
    public List<? extends Integer> fundsByLevel() {
        return ServerConfig.FUNDS_BY_LEVEL.get();
    }

    @Override
    public int fundsWithoutLevel() {
        return ServerConfig.FUNDS_WITHOUT_LEVEL.get();
    }

    @Override
    public int fundsVillages() {
        return ServerConfig.FUNDS_VILLAGES.get();
    }

    @Override
    public boolean steadyPrices() {
        return ServerConfig.STEADY_PRICES.get().isOn(preset());
    }

    @Override
    public boolean limitsDiscounts() {
        return ServerConfig.DISCOUNT_LIMIT.get().isOn(preset());
    }

    @Override
    public int mostDiscount() {
        return ServerConfig.MOST_DISCOUNT.get();
    }

    @Override
    public int mostBonus() {
        return ServerConfig.MOST_BONUS.get();
    }

    @Override
    public boolean hasSales() {
        return ServerConfig.SALES.get().isOn(preset());
    }

    @Override
    public double saleChance() {
        return ServerConfig.SALE_CHANCE.get();
    }

    @Override
    public int leastSale() {
        return ServerConfig.LEAST_SALE.get();
    }

    @Override
    public int mostSale() {
        return ServerConfig.MOST_SALE.get();
    }

    @Override
    public int saleGoods() {
        return ServerConfig.SALE_GOODS.get();
    }

    @Override
    public int saleLevel() {
        return ServerConfig.SALE_LEVEL.get();
    }

    @Override
    public boolean hasRegularSales() {
        return ServerConfig.REGULAR_SALES.get().isOn(preset());
    }

    @Override
    public int regularDays() {
        return ServerConfig.REGULAR_DAYS.get();
    }

    @Override
    public boolean hasDemand() {
        return buysFoundItems() && ServerConfig.DEMAND.get().isOn(preset());
    }

    @Override
    public double demandChance() {
        return ServerConfig.DEMAND_CHANCE.get();
    }

    @Override
    public int demandBonus() {
        return ServerConfig.DEMAND_BONUS.get();
    }

    @Override
    public boolean gamblerAppears() {
        return ServerConfig.GAMBLER.get().isOn(preset());
    }

    @Override
    public int gamblerChance() {
        return ServerConfig.GAMBLER_CHANCE.get();
    }

    @Override
    public int gamblerChanceStep() {
        return ServerConfig.GAMBLER_CHANCE_STEP.get();
    }

    @Override
    public int gamblerMostChance() {
        return ServerConfig.GAMBLER_MOST_CHANCE.get();
    }

    @Override
    public int gamblerSeatTicks() {
        return ServerConfig.GAMBLER_BOAT.get() * 1200;
    }

    @Override
    public int gamblerPause() {
        return ServerConfig.GAMBLER_PAUSE.get();
    }

    @Override
    public int gamblerDistance() {
        return ServerConfig.GAMBLER_DISTANCE.get();
    }

    @Override
    public int gamblerStayTicks() {
        return ServerConfig.GAMBLER_STAY.get() * 1200;
    }

    @Override
    public boolean rerollEnabled() {
        return ServerConfig.REROLL_ENABLED.get();
    }

    @Override
    public List<? extends String> rerollExcluded() {
        return ServerConfig.REROLL_EXCLUDED.get();
    }

    @Override
    public boolean leavesItemsOnGround() {
        return ServerConfig.LEAVE_ITEMS_ON_GROUND.get();
    }

    @Override
    public boolean tradesFullBoxes() {
        return ServerConfig.TRADE_FULL_BOXES.get();
    }

    @Override
    public List<? extends String> usualCustomData() {
        return ServerConfig.USUAL_CUSTOM_DATA.get();
    }

    @Override
    public boolean editorOperatorsOnly() {
        return ServerConfig.EDITOR_OPERATORS_ONLY.get();
    }

    @Override
    public boolean tellsWhoTrades() {
        return ServerConfig.BUSY_MESSAGE.get();
    }

    @Override
    public boolean tellsWhoWaits() {
        return ServerConfig.WAITING_MESSAGE.get();
    }

    @Override
    public boolean swapsEnabled() {
        return ServerConfig.PLAYER_TRADING.get();
    }

    @Override
    public double swapDistance() {
        return ServerConfig.TRADE_DISTANCE.get();
    }

    @Override
    public int declinePauseTicks() {
        return ServerConfig.DECLINE_PAUSE.get() * 20;
    }

    @Override
    public int swapQuietTicks() {
        return ServerConfig.QUIET_SECONDS.get() * 20;
    }

    @Override
    public boolean swapChat() {
        return ServerConfig.TRADE_CHAT.get();
    }

    @Override
    public boolean logsSwaps() {
        return ServerConfig.LOG_TRADES.get();
    }

    @Override
    public boolean damageEndsSwaps() {
        return ServerConfig.DAMAGE_ENDS_TRADE.get();
    }

    @Override
    public List<? extends Integer> stallPlaces() {
        return ServerConfig.STALL_PLACES.get();
    }

    @Override
    public List<? extends Integer> stallExperience() {
        return ServerConfig.STALL_EXPERIENCE.get();
    }

    @Override
    public boolean stallFilterLevels() {
        return ServerConfig.STALL_FILTER_LEVELS.get();
    }

    @Override
    public int stallGroupLevel() {
        return ServerConfig.STALL_GROUP_LEVEL.get();
    }

    @Override
    public int stallEverythingLevel() {
        return ServerConfig.STALL_EVERYTHING_LEVEL.get();
    }

    @Override
    public List<? extends Integer> stallTemplates() {
        return ServerConfig.STALL_TEMPLATES.get();
    }

    @Override
    public int stallMost() {
        return ServerConfig.STALL_MOST.get();
    }

    @Override
    public String stallLimitHint() {
        return ServerConfig.STALL_LIMIT_HINT.get();
    }

    @Override
    public int stallExperiencePerTrade() {
        return ServerConfig.STALL_EXPERIENCE_PER_TRADE.get();
    }

    @Override
    public int stallTradesPerCustomer() {
        return ServerConfig.STALL_TRADES_PER_CUSTOMER.get();
    }

    @Override
    public boolean partiesBringExperience() {
        return !ServerConfig.STALL_PARTY_WITHOUT_EXPERIENCE.get();
    }

    @Override
    public List<? extends String> disabledSkins() {
        return ServerConfig.DISABLED_SKINS.get();
    }

    @Override
    public boolean tellsAboutFinds() {
        return ServerConfig.MYSTERY_NEWS.get();
    }

    @Override
    public boolean tellsAboutSkins() {
        return ServerConfig.SKIN_MESSAGE.get();
    }

    @Override
    public boolean logsStalls() {
        return ServerConfig.STALL_LOG.get();
    }

    @Override
    public boolean usesFtbChunks() {
        return ServerConfig.USE_FTB_CHUNKS.get();
    }

    @Override
    public boolean onlyOnOwnClaim() {
        return ServerConfig.ONLY_ON_OWN_CLAIM.get();
    }

    @Override
    public ClaimRule partyClaims() {
        return ServerConfig.PARTY_CLAIMS.get();
    }

    @Override
    public int stallsPerMarket() {
        return ServerConfig.STALLS_PER_MARKET.get();
    }

    @Override
    public int marketFreeBlocks() {
        return ServerConfig.MARKET_FREE_BLOCKS.get();
    }

    @Override
    public int clearAfterDays() {
        return ServerConfig.CLEAR_AFTER_DAYS.get();
    }
}
