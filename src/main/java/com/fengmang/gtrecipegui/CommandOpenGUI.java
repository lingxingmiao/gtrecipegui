package com.fengmang.gtrecipegui;

import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;

/**
 * Client-side command /gtrc - opens the GT recipe editor GUI.
 * Implements ICommand directly (client command standard, avoids CommandBase's server assumptions).
 */
public class CommandOpenGUI implements ICommand {

    @Nonnull
    @Override
    public String getName() {
        return "gtrc";
    }

    @Nonnull
    @Override
    public String getUsage(@Nonnull ICommandSender sender) {
        return "/gtrc - Open the GT recipe generator GUI";
    }

    @Nonnull
    @Override
    public List<String> getAliases() {
        return Collections.singletonList("gtrecipe");
    }

    @Override
    public void execute(@Nonnull MinecraftServer server, @Nonnull ICommandSender sender, @Nonnull String[] args) {
        GTRecipeGUI.openGui();
    }

    @Override
    public boolean checkPermission(@Nonnull MinecraftServer server, @Nonnull ICommandSender sender) {
        return true; // any player can use
    }

    @Nonnull
    @Override
    public List<String> getTabCompletions(@Nonnull MinecraftServer server, @Nonnull ICommandSender sender,
                                          @Nonnull String[] args, @Nullable BlockPos targetPos) {
        return Collections.emptyList();
    }

    @Override
    public boolean isUsernameIndex(@Nonnull String[] args, int index) {
        return false;
    }

    @Override
    public int compareTo(@Nonnull ICommand o) {
        return this.getName().compareTo(o.getName());
    }
}
