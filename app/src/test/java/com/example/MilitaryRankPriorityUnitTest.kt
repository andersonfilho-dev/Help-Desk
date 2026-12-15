package com.example

import com.example.domain.model.AccountStatus
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.PasswordStrength
import com.example.domain.model.RegistrationValidators
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketQueueSorter
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MilitaryRankPriorityUnitTest {

    private fun ticket(
        id: String,
        rank: MilitaryRank,
        priority: TicketPriority = TicketPriority.MEDIA,
        status: TicketStatus = TicketStatus.ABERTO,
        openedAt: String = "2026-12-15T10:00:00Z"
    ) = Ticket(
        id = id,
        protocol = "STI-2026-$id",
        requesterId = "u-$id",
        requesterName = "${rank.shortTitle} Teste",
        requesterRank = rank,
        requesterRankLevel = rank.level,
        sector = "STI",
        title = "Chamado $id",
        description = "Descrição $id",
        category = TicketCategory.HARDWARE,
        priority = priority,
        status = status,
        openedAt = openedAt
    )

    @Test
    fun `only 01 TC and 02 MAJ have absolute command priority`() {
        assertTrue(MilitaryRank.TC.isCommandPriority)
        assertTrue(MilitaryRank.MAJ.isCommandPriority)
        assertFalse(MilitaryRank.GEN_EX.isCommandPriority)
        assertFalse(MilitaryRank.CEL.isCommandPriority)
        assertFalse(MilitaryRank.CAP.isCommandPriority)
        assertFalse(MilitaryRank.SGT_3.isCommandPriority)
        assertFalse(MilitaryRank.SD_EV.isCommandPriority)

        val levels = MilitaryRank.entries.map { it.level }
        assertEquals(levels.distinct().size, levels.size)
    }

    @Test
    fun `01 TC and 02 MAJ bypass everyone while other ranks merge priority and hierarchy`() {
        val celCritical = ticket("cel_crit", MilitaryRank.CEL, priority = TicketPriority.CRITICA)
        val sgtCritical = ticket("sgt_crit", MilitaryRank.SGT_3, priority = TicketPriority.CRITICA)
        val capHigh = ticket("cap_high", MilitaryRank.CAP, priority = TicketPriority.ALTA)
        val sdCritical = ticket("sd_crit", MilitaryRank.SD_EV, priority = TicketPriority.CRITICA)
        val capMedium = ticket("cap_med", MilitaryRank.CAP, priority = TicketPriority.MEDIA)
        val sgtMedium = ticket("sgt_med", MilitaryRank.SGT_1, priority = TicketPriority.MEDIA)
        val sdMedium = ticket("sd_med", MilitaryRank.SD_EV, priority = TicketPriority.MEDIA)
        val majLow = ticket("maj_02", MilitaryRank.MAJ, priority = TicketPriority.BAIXA)
        val tcLow = ticket("tc_01", MilitaryRank.TC, priority = TicketPriority.BAIXA)
        val tcResolved = ticket("tc_done", MilitaryRank.TC, priority = TicketPriority.CRITICA, status = TicketStatus.RESOLVIDO)

        val sorted = TicketQueueSorter.sortByHierarchyAndPriority(
            listOf(sdMedium, capMedium, sdCritical, capHigh, sgtCritical, celCritical, sgtMedium, majLow, tcLow, tcResolved)
        )

        assertEquals(
            listOf("tc_01", "maj_02", "cel_crit", "sgt_crit", "cap_high", "sd_crit", "cap_med", "sgt_med", "sd_med", "tc_done"),
            sorted.map { it.id }
        )
    }

    @Test
    fun `rank parser handles 01 02 and common military abbreviations`() {
        assertEquals(MilitaryRank.TC, MilitaryRank.fromApi("01"))
        assertEquals(MilitaryRank.TC, MilitaryRank.fromApi("TEN CEL"))
        assertEquals(MilitaryRank.MAJ, MilitaryRank.fromApi("02"))
        assertEquals(MilitaryRank.MAJ, MilitaryRank.fromApi("major"))
        assertEquals(MilitaryRank.TEN_2, MilitaryRank.fromApi("TEN"))
        assertEquals(MilitaryRank.TEN_1, MilitaryRank.fromApi("1° TEN"))
        assertEquals(MilitaryRank.SGT_3, MilitaryRank.fromApi("SGT"))
        assertEquals(MilitaryRank.SD_EP, MilitaryRank.fromApi("SD"))
        assertEquals(MilitaryRank.ST, MilitaryRank.fromApi("Subtenente"))
        assertEquals(MilitaryRank.TERCEIRIZADO, MilitaryRank.fromApi("TERC"))
    }

    @Test
    fun `primary identity formats military war name and avoids fake ranks for civilians`() {
        val military = UserProfile(
            id = "u1",
            fullName = "Carlos Eduardo Azevedo",
            email = "azevedo@4dsup.eb.mil.br",
            sector = "STI",
            role = UserRole.TECNICO,
            status = AccountStatus.APROVADO,
            bond = EmploymentBond.MILITAR,
            rank = MilitaryRank.SGT_3,
            warName = "Azevedo"
        )
        assertEquals("3º Sgt Azevedo", military.displayName)

        val civilian = UserProfile(
            id = "u2",
            fullName = "Maria Clara Souza",
            email = "maria@4dsup.eb.mil.br",
            sector = "SALC",
            role = UserRole.USUARIO,
            status = AccountStatus.APROVADO,
            bond = EmploymentBond.SERVIDOR_CIVIL,
            rank = MilitaryRank.CIVIL,
            warName = ""
        )
        assertEquals("Maria Clara Souza", civilian.displayName)
        assertEquals("Servidor civil • SALC", civilian.identityDetail)

        val contractor = UserProfile(
            id = "u3",
            fullName = "João Pedro Mendes",
            email = "joao@empresa.com",
            sector = "Almoxarifado",
            role = UserRole.USUARIO,
            status = AccountStatus.PENDENTE,
            bond = EmploymentBond.TERCEIRIZADO,
            rank = MilitaryRank.TERCEIRIZADO,
            warName = "João Mendes"
        )
        assertEquals("João Mendes", contractor.displayName)
    }

    @Test
    fun `email and password strength validators behave accurately`() {
        assertTrue(RegistrationValidators.isValidEmail("azevedo@4dsup.eb.mil.br"))
        assertFalse(RegistrationValidators.isValidEmail("sem-arroba"))
        assertFalse(RegistrationValidators.isValidEmail("teste@dominio"))

        assertEquals(PasswordStrength.EMPTY, RegistrationValidators.evaluatePasswordStrength(""))
        assertEquals(PasswordStrength.WEAK, RegistrationValidators.evaluatePasswordStrength("123456"))
        assertEquals(PasswordStrength.FAIR, RegistrationValidators.evaluatePasswordStrength("senha123"))
        assertEquals(PasswordStrength.GOOD, RegistrationValidators.evaluatePasswordStrength("Senha123"))
        assertEquals(PasswordStrength.STRONG, RegistrationValidators.evaluatePasswordStrength("Senha@2026!"))
    }
}
