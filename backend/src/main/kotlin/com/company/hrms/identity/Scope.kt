package com.company.hrms.identity

enum class DataScope(val rank: Int) {
    SELF(1),
    TEAM(2),
    DEPT(3),
    BRANCH(4),
    COMPANY(5);

    fun maxOf(other: DataScope?): DataScope {
        if (other == null) return this
        return if (this.rank >= other.rank) this else other
    }
}

