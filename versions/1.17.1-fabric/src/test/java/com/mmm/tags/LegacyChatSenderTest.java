package com.mmm.tags;

import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LegacyChatSenderTest {
    @Test void onlyReplacesTheSenderInTeamChat() {
        var team = new LiteralText("[VIP]");
        var body = new LiteralText("OtherMiner sent a message");
        var input = new TranslatableText("chat.type.team.text", team, "Miner", body);
        var sibling = new LiteralText("!");
        input.append(sibling);
        var result = (TranslatableText) TierNameFormatter.chatSender(input, sender -> {
            assertEquals("Miner", sender.getString());
            return new LiteralText("new");
        });
        assertSame(team, result.getArgs()[0]);
        assertSame(body, result.getArgs()[2]);
        assertSame(sibling, result.getSiblings().get(0));
        assertEquals("Miner", input.getArgs()[1]);
        assertEquals("new", ((LiteralText)result.getArgs()[1]).getString());
    }

    @Test void ignoresBodyMentionsAndUnknownMessageFormats() {
        assertNull(TierNameFormatter.chatSender(new TranslatableText("chat.type.text",
                new LiteralText("SheronMan").append(" hola"), ""), t -> fail()));
        assertNull(TierNameFormatter.chatSender(new LiteralText("message about Miner"), t -> fail()));
        assertNull(TierNameFormatter.chatSender(new TranslatableText("commands.some.message", "Miner", "body"), t -> fail()));
    }
}
