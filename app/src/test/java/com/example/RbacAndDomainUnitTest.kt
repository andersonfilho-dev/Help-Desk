package com.example

import com.example.domain.model.AccountStatus
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RbacAndDomainUnitTest {

    private fun profile(role: UserRole, status: AccountStatus) = UserProfile(
        id = "user-1",
        fullName = "Militar Teste",
        email = "teste@4dsup.eb.mil.br",
        sector = "STI",
        role = role,
        status = status
    )

    @Test
    fun pendingOrSuspendedAccountsAreBlockedFromAllOperationalActions() {
        val pendingAdmin = profile(UserRole.ADMINISTRADOR, AccountStatus.PENDENTE)
        val suspendedTech = profile(UserRole.TECNICO, AccountStatus.SUSPENSO)
        val rejectedUser = profile(UserRole.USUARIO, AccountStatus.REJEITADO)

        assertFalse(RbacPolicy.isOperational(pendingAdmin))
        assertFalse(RbacPolicy.canAccessAdminPanel(pendingAdmin))
        assertFalse(RbacPolicy.canAttendTickets(suspendedTech))
        assertFalse(RbacPolicy.canCreateTicket(rejectedUser))
    }

    @Test
    fun regularUserCannotAccessAdminInventoryOrDeleteTickets() {
        val user = profile(UserRole.USUARIO, AccountStatus.APROVADO)
        assertTrue(RbacPolicy.isOperational(user))
        assertTrue(RbacPolicy.canCreateTicket(user))
        assertTrue(RbacPolicy.canCommentOnTicket(user))
        assertFalse(RbacPolicy.canAccessAdminPanel(user))
        assertFalse(RbacPolicy.canAttendTickets(user))
        assertFalse(RbacPolicy.canManageInventory(user))
        assertFalse(RbacPolicy.canDeleteTicket(user))
        assertFalse(RbacPolicy.canViewReports(user))
    }

    @Test
    fun consultaUserIsStrictlyReadOnly() {
        val consulta = profile(UserRole.CONSULTA, AccountStatus.APROVADO)
        assertTrue(RbacPolicy.isOperational(consulta))
        assertTrue(RbacPolicy.canViewReports(consulta))
        assertFalse(RbacPolicy.canCreateTicket(consulta))
        assertFalse(RbacPolicy.canCommentOnTicket(consulta))
        assertFalse(RbacPolicy.canManageInventory(consulta))
    }

    @Test
    fun adminCannotPromoteUsersToAdminOrSuperadmin() {
        val admin = profile(UserRole.ADMINISTRADOR, AccountStatus.APROVADO)
        val superadmin = profile(UserRole.SUPERADMIN, AccountStatus.APROVADO)

        assertTrue(RbacPolicy.canAccessAdminPanel(admin))
        assertTrue(RbacPolicy.canAssignRole(admin, UserRole.TECNICO))
        assertTrue(RbacPolicy.canAssignRole(admin, UserRole.USUARIO))
        assertFalse(RbacPolicy.canAssignRole(admin, UserRole.ADMINISTRADOR))
        assertFalse(RbacPolicy.canAssignRole(admin, UserRole.SUPERADMIN))

        assertTrue(RbacPolicy.canAssignRole(superadmin, UserRole.ADMINISTRADOR))
        assertTrue(RbacPolicy.canAssignRole(superadmin, UserRole.SUPERADMIN))
    }

    @Test
    fun domainEnumsMapApiValuesSafely() {
        assertEquals(TicketCategory.ACESSO_E_CONTAS, TicketCategory.fromApi("Acesso e contas"))
        assertEquals(TicketStatus.EM_ANDAMENTO, TicketStatus.fromApi("Em andamento"))
        assertEquals(TicketPriority.CRITICA, TicketPriority.fromApi("Critica"))
        assertTrue(TicketStatus.RESOLVIDO.isClosedOrDone)
        assertFalse(TicketStatus.ABERTO.isClosedOrDone)
    }
}
