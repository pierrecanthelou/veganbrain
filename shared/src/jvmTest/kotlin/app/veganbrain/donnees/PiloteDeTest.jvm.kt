package app.veganbrain.donnees

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.veganbrain.donnees.sql.BaseCarnet

internal actual fun piloteDeTest(): SqlDriver =
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BaseCarnet.Schema.create(it) }
