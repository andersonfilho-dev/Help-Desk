package com.example.domain.policy

import com.example.domain.model.AccountStatus
import com.example.domain.model.Ticket
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole

/**
 * Matriz de autorização no cliente (UX apenas — a segurança real é garantida pelas Firebase Firestore Security Rules).
 */
object RbacPolicy {

    fun isOperational(profile: UserProfile?): Boolean =
        profile != null && profile.status == AccountStatus.APROVADO

    fun isStandardUser(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role == UserRole.USUARIO

    fun canViewOwnEquipment(profile: UserProfile?): Boolean =
        isOperational(profile)

    fun canAccessAdminPanel(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role in setOf(UserRole.SUPERADMIN, UserRole.ADMINISTRADOR)

    fun canManageAdmins(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role == UserRole.SUPERADMIN

    fun canAttendTickets(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role in setOf(
            UserRole.SUPERADMIN,
            UserRole.ADMINISTRADOR,
            UserRole.TECNICO
        )

    fun canViewAllTickets(profile: UserProfile?): Boolean =
        canViewReports(profile)

    fun canCreateTicket(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA

    fun canCommentOnTicket(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA

    fun canViewTicket(profile: UserProfile?, ticket: Ticket): Boolean {
        if (!isOperational(profile)) return false
        return when (profile!!.role) {
            UserRole.SUPERADMIN, UserRole.ADMINISTRADOR, UserRole.TECNICO, UserRole.CONSULTA -> true
            UserRole.USUARIO -> ticket.requesterId == profile.id
        }
    }

    fun canEditOwnTicket(profile: UserProfile?, ticket: Ticket): Boolean {
        if (!isOperational(profile)) return false
        if (profile!!.role == UserRole.CONSULTA) return false
        if (canAttendTickets(profile)) return true
        return ticket.requesterId == profile.id && ticket.status in setOf(
            TicketStatus.ABERTO,
            TicketStatus.AGUARDANDO_ATENDIMENTO,
            TicketStatus.AGUARDANDO_USUARIO
        )
    }

    fun canDeleteTicket(profile: UserProfile?): Boolean =
        canAccessAdminPanel(profile)

    fun canManageInventory(profile: UserProfile?): Boolean =
        canAttendTickets(profile)

    fun canRegisterMaintenance(profile: UserProfile?): Boolean =
        canAttendTickets(profile)

    fun canViewReports(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role in setOf(
            UserRole.SUPERADMIN,
            UserRole.ADMINISTRADOR,
            UserRole.TECNICO,
            UserRole.CONSULTA
        )

    /**
     * Hierarquia administrativa estrita:
     * - Ninguém altera o próprio status/perfil ou se exclui.
     * - ADMINISTRADOR não pode gerenciar SUPERADMIN nem outro ADMINISTRADOR (proteção entre pares).
     * - Apenas SUPERADMIN pode gerenciar contas ADMINISTRADOR e SUPERADMIN.
     */
    fun canManageUser(actor: UserProfile?, target: UserProfile): Boolean {
        if (!canAccessAdminPanel(actor)) return false
        if (actor!!.id == target.id) return false
        return when (actor.role) {
            UserRole.SUPERADMIN -> true
            UserRole.ADMINISTRADOR -> target.role !in setOf(UserRole.SUPERADMIN, UserRole.ADMINISTRADOR)
            else -> false
        }
    }

    fun canManageUserRank(actor: UserProfile?, target: UserProfile): Boolean {
        if (!canAccessAdminPanel(actor)) return false
        if (actor!!.id == target.id) return true
        return canManageUser(actor, target)
    }

    fun canAssignRole(actor: UserProfile?, targetNewRole: UserRole): Boolean {
        if (!canAccessAdminPanel(actor)) return false
        return when (actor!!.role) {
            UserRole.SUPERADMIN -> true
            UserRole.ADMINISTRADOR -> targetNewRole !in setOf(UserRole.SUPERADMIN, UserRole.ADMINISTRADOR)
            else -> false
        }
    }

    fun canDeleteUser(actor: UserProfile?, target: UserProfile): Boolean {
        if (!canManageUser(actor, target)) return false
        if (target.role == UserRole.SUPERADMIN) return false
        return true
    }

    fun canSendBroadcastNotification(actor: UserProfile?): Boolean =
        canAccessAdminPanel(actor)

    fun canAccessChatHub(profile: UserProfile?): Boolean =
        isOperational(profile)

    fun canCreateSupportDeskChat(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA

    fun canAccessStiTeamChat(profile: UserProfile?): Boolean =
        canAttendTickets(profile)

    fun canSendChatMessage(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA
}
