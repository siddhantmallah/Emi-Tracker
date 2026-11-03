package com.loanly.app.scan

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.IncomingMessage
import com.loanly.app.data.ReviewState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// The one place where parsed fields and stored rows are mapped, in both directions.

fun DetectedMessage.receivedOn(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(receivedAt).atZone(zone).toLocalDate()

/** Rebuilds what the parser found, for re-deciding a stored message. */
fun DetectedMessage.parsed() = ParsedMessage(
    kind = kind,
    amount = amount,
    lender = lender,
    accountTail = accountTail,
    dueDate = dueDate,
    balance = balance,
    rate = rate,
    merchant = merchant,
    category = category,
    autoDebit = autoDebit,
)

fun ParsedMessage.toRow(m: IncomingMessage, state: ReviewState, loanId: Long?, note: String, fingerprint: String) = DetectedMessage(
    source = m.source,
    sender = m.sender,
    body = m.body.take(1_000),
    receivedAt = m.receivedAt,
    kind = kind,
    amount = amount,
    lender = lender,
    accountTail = accountTail,
    dueDate = dueDate,
    balance = balance,
    rate = rate,
    merchant = merchant,
    category = category,
    autoDebit = autoDebit,
    loanId = loanId,
    state = state,
    note = note,
    fingerprint = fingerprint,
)
