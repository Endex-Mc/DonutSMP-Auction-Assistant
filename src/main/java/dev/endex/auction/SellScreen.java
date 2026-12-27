package dev.endex.auction;

import java.net.URI;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

final class SellScreen extends Screen {
    private static final double AFTER_TAX = 0.98;
    private static final long UNDERCUT = 1000;

    // Remembered "sell all" price, so the next press of I uses it for the same item.
    private static ItemStack batchItem = ItemStack.EMPTY;
    private static long batchEach;

    private final ItemStack stack;
    private boolean all, editing, requested;
    private double cheapest = -1;
    private long customEach = -1, customStack = -1;
    private String status = "Checking the auction house...";
    private EditBox input;

    SellScreen(ItemStack stack) {
        super(Component.literal("DonutSMP Auction Assistant"));
        this.stack = stack;
        if (ItemStack.isSameItemSameComponents(stack, batchItem)) {
            all = true;
            customEach = batchEach;
        }
    }

    @Override
    protected void init() {
        int x = width / 2 - 110, y = height / 2 - 95;
        input = new EditBox(font, x + 10, y + 100, 150, 20, Component.literal("Value"));
        input.setMaxLength(100);
        boolean needsKey = Prices.key().isEmpty();
        if (needsKey || editing) {
            addRenderableWidget(input);
            addRenderableWidget(Button.builder(Component.literal(needsKey ? "Save key" : "Set"), b -> {
                if (needsKey) {
                    if (input.getValue().isBlank()) return;
                    Prices.saveKey(input.getValue());
                } else {
                    long value = parse(input.getValue());
                    if (value <= 0) { status = "Enter a price like 95k or 1.2m"; return; }
                    if (all) customEach = value; else customStack = value;
                    editing = false;
                }
                rebuildWidgets();
            }).bounds(x + 165, y + 100, 45, 20).build());
        }
        if (!needsKey && !requested) lookUp();

        Button yes = addRenderableWidget(Button.builder(Component.literal("Yes").withStyle(ChatFormatting.GREEN), b -> confirm())
                .bounds(x + 10, y + 125, 64, 20).build());
        yes.active = price() > 0;
        addRenderableWidget(Button.builder(Component.literal("Change price"), b -> { editing = true; rebuildWidgets(); })
                .bounds(x + 78, y + 125, 84, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel").withStyle(ChatFormatting.RED), b -> {
            batchItem = ItemStack.EMPTY;
            onClose();
        }).bounds(x + 166, y + 125, 44, 20).build());

        Component mode = all
                ? Component.literal(stack.getCount() > 1 ? "Sell Stack" : "Sell One").withStyle(ChatFormatting.GREEN)
                : Component.literal("Sell all from inventory");
        addRenderableWidget(Button.builder(mode, b -> {
            all = !all;
            editing = false;
            batchItem = ItemStack.EMPTY;
            rebuildWidgets();
        }).bounds(x + 10, y + 149, 200, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Support me here!"),
                        ConfirmLinkScreen.confirmLink(this, URI.create("https://buymeacoffee.com/supportendex")))
                .bounds(x + 50, y + 186, 120, 16).build());
    }

    private void lookUp() {
        requested = true;
        if (!stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY)) {
            status = "Has items inside: set your own price";
            return;
        }
        Prices.cheapestEach(stack).whenComplete((result, error) -> minecraft.execute(() -> {
            if (error != null) status = "Price lookup failed. Check your API key.";
            else if (result < 0) status = "No matching listing: set your own price";
            else {
                cheapest = result;
                status = "Cheapest: " + money(Math.round(result)) + " each";
            }
            if (minecraft.gui.screen() == this) rebuildWidgets();
        }));
    }

    /** Price of the listing for the held stack. */
    private long price() {
        int count = stack.getCount();
        if (all && customEach > 0) return customEach * count;
        if (!all && customStack > 0) return customStack;
        if (cheapest < 0) return -1;
        return (long) Math.floor(cheapest * count * AFTER_TAX) - UNDERCUT;
    }

    private void confirm() {
        ItemStack held = minecraft.player.getMainHandItem();
        if (!ItemStack.matches(held, stack)) {
            status = "Your held item changed. Press I again.";
            return;
        }
        if (all) {
            batchItem = stack.copy();
            batchEach = customEach > 0 ? customEach : price() / stack.getCount();
        }
        // Only fills in the chat box. The player sends it by pressing Enter.
        minecraft.gui.setScreen(new ChatScreen("/ah sell " + price(), false));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // No blur or darkening, so the world stays visible.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = width / 2 - 110, y = height / 2 - 95, mid = width / 2;
        g.fill(x - 3, y - 3, x + 223, y + 209, 0xE0030522);
        g.fill(x - 1, y - 1, x + 221, y + 207, 0xFF004CFF);
        g.fill(x + 1, y + 1, x + 219, y + 205, 0xB0030522);
        g.fill(x + 1, y + 1, x + 219, y + 19, 0xE00094FF);
        g.fill(x + 1, y + 19, x + 219, y + 21, 0xFF0AC8FF);
        g.centeredText(font, title, mid, y + 6, 0xFFFFFFFF);
        g.fakeItem(stack, mid - 8, y + 26);

        if (Prices.key().isEmpty()) {
            g.centeredText(font, "Type /api in game, then paste your key:", mid, y + 60, 0xFFFFD59A);
        } else {
            int count = 0, listings = 0;
            for (ItemStack other : minecraft.player.getInventory().getNonEquipmentItems()) {
                if (ItemStack.isSameItemSameComponents(other, stack)) {
                    count += other.getCount();
                    listings++;
                }
            }
            Component name = stack.getHoverName();
            Component question = all
                    ? Component.literal("Would you like to sell ")
                            .append(Component.literal("ALL").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                    : Component.literal("Would you like to sell " + stack.getCount() + "x");
            g.centeredText(font, question, mid, y + 46, 0xFFFFFFFF);
            g.centeredText(font, name, mid, y + 58, 0xFF0AC8FF);
            g.centeredText(font, price() > 0 ? "for " + money(price()) + "?" : "Price not set", mid, y + 70, 0xFFFFD59A);
            g.centeredText(font, all ? count + " items left, " + listings + " listing(s), one at a time" : status,
                    mid, y + 84, 0xFFAAB4FF);
            if (all && !editing) g.centeredText(font, status, mid, y + 108, 0xFF8890C0);
        }
        g.centeredText(font, "Made by Endex", mid, y + 174, 0xFFFFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static long parse(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("$", "");
        long multiplier = s.endsWith("k") ? 1_000L : s.endsWith("m") ? 1_000_000L : s.endsWith("b") ? 1_000_000_000L : 1L;
        if (multiplier > 1) s = s.substring(0, s.length() - 1);
        try { return Math.round(Double.parseDouble(s) * multiplier); } catch (NumberFormatException e) { return -1; }
    }

    private static String money(long value) {
        return "$" + String.format(Locale.US, "%,d", value);
    }
}
