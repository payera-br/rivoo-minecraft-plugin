package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.platform.PluginImpl;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A entrada do plugin em qualquer servidor Bukkit (Spigot, Paper, Purpur, Folia; 1.8.8 ao mais novo).
 * Em Java 8: escolhe a implementação ao ligar. Paper novo em Java 21 usa a completa (módulo paper:
 * barra do Pix, fogos, resposta dos comandos do jogo); o resto usa a deste módulo.
 */
public final class RivooBootstrap extends JavaPlugin {
    static final String PAPER_IMPL = "dev.rivoo.minecraft.paper.PaperRivoo";

    private PluginImpl impl;

    @Override
    public void onEnable() {
        impl = Platform.modernPaper() ? paper() : null;
        if (impl == null) impl = new LegacyRivoo(this);
        impl.enable();
    }

    private PluginImpl paper() {
        try {
            return (PluginImpl) Class.forName(PAPER_IMPL).getConstructor(JavaPlugin.class).newInstance(this);
        } catch (ReflectiveOperationException | LinkageError e) {
            getLogger().warning("Implementação do Paper indisponível (" + e + "); usando a compatível.");
            return null;
        }
    }

    @Override
    public void onDisable() {
        if (impl != null) impl.disable();
        impl = null;
    }
}
