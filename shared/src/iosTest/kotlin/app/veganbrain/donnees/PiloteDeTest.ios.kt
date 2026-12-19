package app.veganbrain.donnees

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.inMemoryDriver
import app.veganbrain.donnees.sql.BaseCarnet

internal actual fun piloteDeTest(): SqlDriver = inMemoryDriver(BaseCarnet.Schema)
