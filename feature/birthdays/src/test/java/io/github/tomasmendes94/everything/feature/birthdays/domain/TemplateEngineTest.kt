package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TemplateEngineTest {

    @Test fun `replaces all placeholders`() {
        val out = TemplateEngine.render("Hi {firstName} ({name}), {age} today!", "Ana Silva", "Ana", 30)
        assertEquals("Hi Ana (Ana Silva), 30 today!", out)
    }

    @Test fun `placeholders are case-insensitive`() {
        assertEquals("Hi Ana, 30", TemplateEngine.render("Hi {FIRSTNAME}, {Age}", "Ana Silva", "Ana", 30))
    }

    @Test fun `first name falls back to the first word of the name`() {
        assertEquals("Hi Ana", TemplateEngine.render("Hi {firstName}", "Ana Silva", null, null))
        assertEquals("Hi Ana", TemplateEngine.render("Hi {firstName}", "Ana Silva", "  ", null))
    }

    @Test fun `unknown age removes only the sentence containing it`() {
        val out = TemplateEngine.render(TemplateEngine.DEFAULT_TEMPLATE, "Ana Silva", "Ana", null)
        assertEquals("Happy birthday, Ana! Hope you have an amazing day!", out)
    }

    @Test fun `known age keeps the default template intact`() {
        val out = TemplateEngine.render(TemplateEngine.DEFAULT_TEMPLATE, "Ana Silva", "Ana", 30)
        assertEquals(
            "Happy birthday, Ana! 🎉 Can't believe you're 30 already. Hope you have an amazing day!",
            out,
        )
    }

    @Test fun `unknown age removes a trailing age sentence without leaving spaces`() {
        assertEquals("Happy birthday, Ana!", TemplateEngine.render("Happy birthday, {firstName}! You're {age}!", "Ana", null, null))
    }

    @Test fun `unknown age removes a whole line and keeps the others`() {
        val template = "Happy birthday {firstName}!\n{age} years young\nSee you soon."
        assertEquals("Happy birthday Ana!\nSee you soon.", TemplateEngine.render(template, "Ana", null, null))
    }

    @Test fun `unknown age keeps intentional blank lines`() {
        val template = "Parabéns {firstName}!\n\nJá são {age} anos.\nBeijinhos"
        assertEquals("Parabéns Ana!\n\nBeijinhos", TemplateEngine.render(template, "Ana", null, null))
    }

    @Test fun `unknown age with nothing left falls back`() {
        assertEquals("Happy birthday, Ana!", TemplateEngine.render("{age} today!", "Ana", null, null))
    }

    @Test fun `empty template falls back`() {
        assertEquals("Happy birthday, Ana!", TemplateEngine.render("   ", "Ana", null, 30))
    }

    @Test fun `regex special characters in names are inserted literally`() {
        assertEquals("Hi \$1 \\o/", TemplateEngine.render("Hi {name}", "\$1 \\o/", null, null))
    }

    @Test fun `unknown placeholders are left alone`() {
        assertEquals("Hi {nickname}", TemplateEngine.render("Hi {nickname}", "Ana", null, null))
    }
}
