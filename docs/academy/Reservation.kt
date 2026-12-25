// Synthetic baseline. Work on an isolated copy and keep the original checks.
data class Request(val id: String, val quantity: Int)
data class Stock(val available: Int)
enum class Rejection { INVALID_QUANTITY, INSUFFICIENT_STOCK }
data class Outcome(val stock: Stock, val rejection: Rejection? = null)
sealed interface Command {
    data class Audit(val id: String) : Command
    data class Notify(val id: String) : Command
}

fun reserve(stock: Stock, request: Request, emit: (Command) -> Unit): Outcome {
    if (request.quantity <= 0) return Outcome(stock, Rejection.INVALID_QUANTITY)
    if (request.quantity > stock.available) return Outcome(stock, Rejection.INSUFFICIENT_STOCK)
    val next = Stock(stock.available - request.quantity)
    emit(Command.Audit(request.id))
    emit(Command.Notify(request.id))
    return Outcome(next)
}

fun main() {
    val commands = mutableListOf<Command>()
    val stock = Stock(2)
    fun attempt(quantity: Int) = reserve(stock, Request("r", quantity)) { commands.add(it) }

    check(attempt(0) == Outcome(stock, Rejection.INVALID_QUANTITY))
    check(attempt(3) == Outcome(stock, Rejection.INSUFFICIENT_STOCK))
    check(commands.isEmpty())
    check(attempt(2) == Outcome(Stock(0)))
    check(commands == listOf(Command.Audit("r"), Command.Notify("r")))
}
