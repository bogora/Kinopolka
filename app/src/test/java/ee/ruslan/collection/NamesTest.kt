package ee.ruslan.collection

import org.junit.Assert.assertEquals
import org.junit.Test

class NamesTest {
    private fun check(name: String, title: String, year: Int, q: String) = assertEquals(Parsed(title, year, q), Names.parse(name))

    @Test fun diskNames() {
        check("12 обезьян (1995) UHD Blu-ray", "12 обезьян", 1995, "4K")
        check("16 кварталов (2006) Blu-ray", "16 кварталов", 2006, "1080p")
        check("Бегущий по лезвию 2049 (2017) UHD Blu-ray", "Бегущий по лезвию 2049", 2017, "4K")
        check("Терминатор 2- Судный день (1991) UHD Blu-ray", "Терминатор 2- Судный день", 1991, "4K")
    }

    @Test fun otherNames() {
        check("Blade.Runner.2049.2017.2160p.UHD.BluRay.REMUX", "Blade Runner 2049", 2017, "4K")
        check("2012 (2009) 1080p", "2012", 2009, "1080p")
        check("1917.2019.BluRay", "1917", 2019, "1080p")
        check("Начало", "Начало", 0, "")
        check("Breaking Bad (2008-2013)", "Breaking Bad", 2008, "")
    }

    @Test fun secondDisk() {
        assertEquals(Parsed("Живые и мертвые", 1963, "4K", "", 2), Names.parse("Живые и мертвые (1963) 02-серия Ultra HD"))
        assertEquals(Parsed("Семь", 0, "", "Se7en"), Names.parse("Семь (Se7en)"))
        assertEquals(Parsed("Убойные каникулы", 0, "", "Tucker and Dale vs. Evil"), Names.parse("Убойные каникулы (Tucker and Dale vs. Evil)"))
        check("Крепкий орешек 4.0 (2007)", "Крепкий орешек 4.0", 2007, "")
        check("Луна 2112 (2009)", "Луна 2112", 2009, "")
        check("Телохранитель (1992) UHD", "Телохранитель", 1992, "4K")
        assertEquals(1 to 6, Names.episode("Futurama - S01E06 - A Fishful of Dollars", 1))
        assertEquals(1, Names.season("Season 01 'Левиафан просыпается'"))
        assertEquals(3, Names.season("Season 03 RenTv"))
    }

    @Test fun sources() {
        assertEquals("UHD Blu-ray", Names.source("Последний бойскаут (1991) UHD Blu-ray.mkv"))
        assertEquals("Blu-ray", Names.source("Последний бойскаут (1991) Blu-ray.mkv"))
        assertEquals("BDRip", Names.source("Телохранитель (1992) BDRip.mkv"))
        assertEquals("", Names.source("Телохранитель (1992).mkv"))
    }

    @Test fun episodes() {
        assertEquals(1 to 2, Names.episode("Show.S01E02.1080p", null))
        assertEquals(3 to 11, Names.episode("Show 3x11", null))
        assertEquals(2 to 5, Names.episode("05. Название", 2))
        assertEquals(2 to 7, Names.episode("Серия 7", 2))
        assertEquals(2 to 7, Names.episode("7 серия", 2))
        assertEquals(4, Names.season("Сезон 4")); assertEquals(4, Names.season("4 сезон"))
        assertEquals(1, Names.season("Season 01")); assertEquals(2, Names.season("S02"))
        assertEquals(null, Names.season("Extras"))
    }

    @Test fun compare() {
        assertEquals(Names.norm("Терминатор 2: Судный день"), Names.norm("Терминатор 2- Судный день"))
        assertEquals(Names.norm("Вспомнить всё"), Names.norm("вспомнить все"))
    }
}
