package com.soraaris.asahicleaner.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AsahiMessagesTest {

    @Test
    void replacesTemplatePlaceholdersCorrectly() {
        assertEquals(
                "距离清扫还有 60秒",
                MessageTemplates.formatItemWarning("距离清扫还有 {time}", "60秒")
        );
        assertEquals(
                "清扫 12 处(共 128 件，入桶 128 件，桶内 4 格)，跳过 3 处",
                MessageTemplates.formatItemCleared(
                        "清扫 {count} 处(共 {items} 件，入桶 {stored} 件，桶内 {stacks} 格)，跳过 {protected} 处",
                        12, 128, 3, 128, 4
                )
        );
        assertEquals(
                "5分钟 后清空 10 格(500 件)",
                MessageTemplates.formatTrashWarning("{time} 后清空 {stacks} 格({items} 件)", "5分钟", 10, 500)
        );
        assertEquals(
                "已倾倒 10 格(500 件)",
                MessageTemplates.formatTrashEmptied("已倾倒 {stacks} 格({items} 件)", 10, 500)
        );
        assertEquals(
                "总计 3200 只，清理了 800 只 [僵尸]",
                MessageTemplates.formatEntityCleared("总计 {total} 只，清理了 {count} 只 [{entity}]", 3200, 800, "僵尸")
        );
    }

    @Test
    void translatesAmpersandColorCodesWhilePreservingNormalAmpersands() {
        assertEquals(
                "\u00A76\u00A7l[Asahi]\u00A7r \u00A7aHello & Welcome!",
                MessageTemplates.translateColorCodes("&6&l[Asahi]&r &aHello & Welcome!")
        );
        assertEquals(
                "Literal &a code",
                MessageTemplates.translateColorCodes("Literal &&a code")
        );
    }
}
