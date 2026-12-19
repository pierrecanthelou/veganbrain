package app.veganbrain.presentation

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.sql.BaseCarnet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope

/** Ouvre la base du téléphone. À appeler une fois, sur le fil principal, pour la vie de l'app. */
fun ouvrirCarnet(): CarnetPresenter =
    CarnetPresenter(Depot(NativeSqliteDriver(BaseCarnet.Schema, "carnet.db"), Dispatchers.Default), MainScope())
