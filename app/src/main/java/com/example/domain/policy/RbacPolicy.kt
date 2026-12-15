package com.example.domain.policy

import com.example.domain.model.AccountStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole

/**
 * Matriz de autorização no cliente (UX apenas — a segurança real é garantida no servidor via RLS e Edge Functions).
 */
object RbacPolicy {

    fun isOperational(profile: UserProfile?): Boolean =
        profile != null && profile.status == AccountStatus.APROVADO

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

    fun canCreateTicket(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA

    fun canCommentOnTicket(profile: UserProfile?): Boolean =
        isOperational(profile) && profile!!.role != UserRole.CONSULTA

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

    fun canAssignRole(actor: UserProfile?, targetNewRole: UserRole): Boolean {
        if (!canAccessAdminPanel(actor)) return false
        return when (actor!!.role) {
            UserRole.SUPERADMIN -> true
            UserRole.ADMINISTRADOR -> targetNewRole !in setOf(UserRole.SUPERADMIN, UserRole.ADMINISTRADOR)
            else -> false
        }
    }

    fun canDeleteUser(actor: UserProfile?, target: UserProfile): Boolean {
        if (!canAccessAdminPanel(actor)) return false
        if (actor!!.id == target.id) return false
        if (target.role == UserRole.SUPERADMIN) return false
        return when (actor.role) {
            UserRole.SUPERADMIN -> true
            UserRole.ADMINISTRADOR -> target.role !in setOf(UserRole.SUPERADMIN, UserRole.ADMINISTRADOR)
            else -> false
        }
    }

    fun canSendBroadcastNotification(actor: UserProfile?): Boolean =
        canAccessAdminPanel(actor)
}
