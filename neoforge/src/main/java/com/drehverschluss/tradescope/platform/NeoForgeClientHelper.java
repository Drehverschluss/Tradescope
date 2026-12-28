package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.client.stall.MovingLayers;
import com.drehverschluss.tradescope.client.stall.StallModel;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.platform.services.IClientHelper;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

public class NeoForgeClientHelper implements IClientHelper {
    @Override
    public boolean screenEnabled() {
        return ClientConfig.SCREEN_ENABLED.get();
    }

    @Override
    public void setScreenEnabled(boolean enabled) {
        ClientConfig.SCREEN_ENABLED.set(enabled);
        ClientConfig.SPEC.save();
    }

    @Override
    public boolean hotbarShown() {
        return ClientConfig.HOTBAR_SHOWN.get();
    }

    @Override
    public void setHotbarShown(boolean shown) {
        ClientConfig.HOTBAR_SHOWN.set(shown);
        ClientConfig.SPEC.save();
    }

    @Override
    public boolean purseButton() {
        return ClientConfig.PURSE_BUTTON.get();
    }

    @Override
    public boolean tradeRequests() {
        return ClientConfig.TRADE_REQUESTS.get();
    }

    @Override
    public void setTradeRequests(boolean allowed) {
        ClientConfig.TRADE_REQUESTS.set(allowed);
        ClientConfig.SPEC.save();
    }

    @Override
    public boolean agreesAtOnce() {
        return ClientConfig.AGREE_AT_ONCE.get();
    }

    @Override
    public void setAgreesAtOnce(boolean agrees) {
        ClientConfig.AGREE_AT_ONCE.set(agrees);
        ClientConfig.SPEC.save();
    }

    @Override
    public boolean stallPreview() {
        return ClientConfig.STALL_PREVIEW.get();
    }

    @Override
    public boolean marketAreas() {
        return ClientConfig.MARKET_AREAS.get();
    }

    @Override
    public int stallNameDistance() {
        return ClientConfig.STALL_NAME_DISTANCE.get();
    }

    @Override
    public boolean stallVillagersLook() {
        return ClientConfig.STALL_VILLAGERS_LOOK.get();
    }

    @Override
    public boolean stallVillagersTalk() {
        return ClientConfig.STALL_VILLAGERS_TALK.get();
    }

    @Override
    public int stallFigureDistance() {
        return ClientConfig.STALL_FIGURE_DISTANCE.get();
    }

    @Override
    public int saleSignDistance() {
        return ClientConfig.SALE_SIGN_DISTANCE.get();
    }

    @Override
    public void setSaleSignDistance(int blocks) {
        ClientConfig.SALE_SIGN_DISTANCE.set(blocks);
        ClientConfig.SPEC.save();
    }

    @Override
    public Screen allSettings(Screen parent) {
        return new ConfigurationScreen(ModList.get().getModContainerById(Constants.MOD_ID).orElseThrow(), parent);
    }

    @Override
    public String style() {
        return ClientConfig.STYLE.get();
    }

    @Override
    public void setStyle(String id) {
        ClientConfig.STYLE.set(id);
        ClientConfig.SPEC.save();
    }

    @Override
    public int stallMotionDistance() {
        return ClientConfig.STALL_MOTION_DISTANCE.get();
    }

    @Override
    public List<List<BakedQuad>> stallQuads(StallData data, Direction facing, boolean moving) {
        return StallModel.parts(data, facing, moving);
    }

    @Override
    public List<BakedQuad> lampQuads(StallForm.Lamp lamp, boolean burns, Direction facing) {
        return StallModel.lampQuads(lamp, burns, facing);
    }

    @Override
    public boolean stallBuildAnimation() {
        return ClientConfig.STALL_BUILD_ANIMATION.get();
    }

    @Override
    public com.drehverschluss.tradescope.client.screen.StallToasts.Mode stallMessages() {
        return ClientConfig.STALL_MESSAGES.get();
    }

    @Override
    public void setStallMessages(com.drehverschluss.tradescope.client.screen.StallToasts.Mode mode) {
        ClientConfig.STALL_MESSAGES.set(mode);
        ClientConfig.SPEC.save();
    }

    @Override
    public boolean mysterySound() {
        return ClientConfig.MYSTERY_SOUND.get();
    }

    @Override
    public boolean mysteryNews() {
        return ClientConfig.MYSTERY_NEWS.get();
    }

    @Override
    public boolean stallMessageSound() {
        return ClientConfig.STALL_MESSAGE_SOUND.get();
    }

    @Override
    public void setStallMessageSound(boolean on) {
        ClientConfig.STALL_MESSAGE_SOUND.set(on);
        ClientConfig.SPEC.save();
    }

    @Override
    public int stallMessageHeight() {
        return ClientConfig.STALL_MESSAGE_HEIGHT.get();
    }

    @Override
    public int stallBoxHeight() {
        return ClientConfig.STALL_BOX_HEIGHT.get();
    }

    @Override
    public RenderType movingLayer(boolean cutout) {
        return cutout ? MovingLayers.CUTOUT : MovingLayers.SOLID;
    }
}
