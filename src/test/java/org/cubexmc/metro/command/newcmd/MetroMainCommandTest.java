package org.cubexmc.metro.command.newcmd;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.cubexmc.metro.Metro;
import org.cubexmc.metro.gui.GuiManager;
import org.cubexmc.metro.manager.LanguageManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MetroMainCommandTest {

    private Metro plugin;
    private GuiManager guiManager;
    private LanguageManager languageManager;
    private MetroMainCommand command;

    @BeforeEach
    void setUp() {
        plugin = mock(Metro.class);
        guiManager = mock(GuiManager.class);
        languageManager = mock(LanguageManager.class);
        when(plugin.getGuiManager()).thenReturn(guiManager);
        when(plugin.getLanguageManager()).thenReturn(languageManager);
        command = new MetroMainCommand(plugin, null, null);
    }

    @Test
    void rootShouldOpenGuiForPermittedPlayer() {
        Player player = mock(Player.class);
        when(player.hasPermission("metro.gui")).thenReturn(true);

        command.root(player);

        verify(guiManager).openMainMenu(player);
    }

    @Test
    void rootShouldKeepGuiPermissionCheck() {
        Player player = mock(Player.class);
        when(player.hasPermission("metro.gui")).thenReturn(false);
        when(languageManager.getMessage("plugin.no_permission")).thenReturn("denied");

        command.root(player);

        verify(player).sendMessage("denied");
        verify(guiManager, never()).openMainMenu(player);
    }

    @Test
    void rootShouldShowConsoleOnlyWhatItCanRun() {
        CommandSender console = mock(CommandSender.class);
        when(console.hasPermission("metro.admin")).thenReturn(true);
        when(console.hasPermission("metro.gui")).thenReturn(true);
        when(languageManager.getMessage(anyString())).thenAnswer(call -> call.getArgument(0));

        command.root(console);

        verify(console).sendMessage("command.help_header");
        verify(console).sendMessage("command.help_line");
        verify(console).sendMessage("command.help_stop");
        verify(console).sendMessage("command.help_portal");
        verify(console).sendMessage("command.help_reload");
        verify(console, never()).sendMessage("command.help_gui");
        verify(guiManager, never()).openMainMenu(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void explicitHelpShouldStillShowHelpForPlayers() {
        Player player = mock(Player.class);
        when(player.spigot()).thenReturn(mock(Player.Spigot.class));
        when(languageManager.getMessage(anyString())).thenAnswer(call -> call.getArgument(0));
        when(languageManager.getMessage(anyString(), org.mockito.ArgumentMatchers.<Map<String, Object>>any()))
                .thenReturn("hint");

        command.help(player);

        verify(player).sendMessage("command.help_header");
        verify(guiManager, never()).openMainMenu(player);
    }
}
