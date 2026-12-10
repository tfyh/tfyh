/**
 * tools-for-your-hobby
 * https://www.tfyh.org
 * Copyright  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.tfyh.api

import io.ktor.client.*
import io.ktor.client.network.sockets.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import javafx.application.Platform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import org.tfyh.api.Container.ResultType
import org.tfyh.control.*
import org.tfyh.data.Codec
import org.tfyh.data.Config
import org.tfyh.data.LocalCacheIF
import org.tfyh.data.NoZoneDateTime
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.User
import kotlin.math.min
import kotlin.time.Clock

/**
 * Queueing and handling of transaction requests for communication with the server.
 * Compile and send messages, asynchronously collect responses and communication errors,
 * parse responses and trigger response processing.
 */

class ApiHandler private constructor(): Cron.Receiver, EventHandlerIF {

    enum class ApiStatusEnum {
        IDLE, BUSY, ALERT
    }

    companion object {

        const val API_VERSION = 4
        const val CACHE_PATH_PENDING = "Api/pending"
        const val CACHE_PATH_DONE = "Api/done"
        const val CACHE_PATH_FAILED = "Api/failed"

        // the #MESSAGE_SEPARATOR_STRING must not contain any regex special
        // character
        // because it is used in "split()" calls as "regex" argument.
        const val MESSAGE_SEPARATOR_STRING = "\n-#|#-\n"
        const val MS_REPLACEMENT_STRING = "\n_#|#_\n"

        private const val API_PAUSE_AFTER_TIMEOUT_MILLIS = 10000L
        private const val TX_COUNT_PER_CONTAINER = 10

        // the fraction of the keep alive period after which the session shall be refreshed
        private const val REFRESH_SESSION_PER_KEEP_ALIVE_PERIOD = 0.5
        // the fraction of the keep alive period after which the container shall be cleared, if not empty
        const val CLEAR_CONTAINER_PER_KEEP_ALIVE_PERIOD = 0.2

        private val instance = ApiHandler()
        fun singleton() = instance
    }

    private val config = Config.singleton()
    private val apiUri = "/tfyh/apiAccess"
    private val apiPostUri = "$apiUri/post_tx.php"
    private val apiUpdateCheckUri = "$apiUri/update_check.php"

    private var apiServerUrl: String = ""

    private var inBootstrap = true
    private var started = false
    fun setStarted(started: Boolean) { this.started = started }
    // the apiSessionId will be provided by the server. It may contain the user password in plain
    // text at session start. The user password will not be stored.
    private var apiSessionId: String = ""
    private var apiUserId: Int = -1
    fun getUserId() = apiUserId
    private var loginResult = "login still to be done"

    // last data update and session activity timestamps (seconds)
    private var lastUpdateCheck = 0L
    private var lastSessionActivity = 0L
    fun setLastSessionActivity(lastSessionActivity: Long) { this.lastSessionActivity = lastSessionActivity }
    private var lastSessionRegenerate = 0L
    // parameters as provided by the server on a session transaction
    private var welcomeMessage = "no server yet connected."
    fun getWelcomeMessage() = welcomeMessage
    private var lastContainerSuccessful = true

    // The following synchronisation defaults must never be 0.
    // download synchronisation period (seconds)
    private var updateCheckPeriod = 90
    private var updatePeriod = 900
    // session inactivity and lifetime timeouts in seconds
    private var keepAlivePeriod = 600  // 10 minutes
    private var sessionLifetime = 10800  // 3 hours

    // transaction queues. Transactions wait in the pending-queue, are processed in the busy-queue
    // and moved to the failed-queue on errors, else dropped after being processed.
    private val pendingQueue: MutableList<Transaction> = mutableListOf()
    fun pendingQueueSize() = pendingQueue.size
    private var lastContainerResult: Container.Result = ResultType.UNDEFINED.result
    fun setLastContainerResult(containerResult: Container.Result) { this.lastContainerResult = containerResult }

    // the first request always goes with the lowest version, then the client shall
    // max out the version based on the server response
    private var transactionId = 42
    // the operation can be paused upon overload detection or timeout
    private var paused = 0L // wait time in milliseconds

    private val container = Container.singleton().apply { setApiHandler(this@ApiHandler) }
    private lateinit var httpClient: HttpClient
    fun setHttpClient(httpClient: HttpClient) { this.httpClient = httpClient }

    private lateinit var localCache: LocalCacheIF
    fun getLocalCache() = localCache
    fun setLocalCache(localCache : LocalCacheIF) { this.localCache = localCache }

    internal val logger = Logger.singleton()

    fun getUrl() = apiServerUrl
    fun setServerUrl(urlSetter: String) {
        apiServerUrl = urlSetter
        if (apiServerUrl.endsWith("/"))
            apiServerUrl.substring(0, apiServerUrl.length - 1)
        if ((apiServerUrl == "http://127.0.0.1") || (apiServerUrl == "http://localhost"))
            apiServerUrl = localCache.localhostUrl() // this replaces the localhost for emulators
    }
    private var serverTimeZone: String = "unknown"
    fun getServerTimeZone() = serverTimeZone

    fun getApiStatus(): ApiStatusEnum {
        return when (lastContainerResult.code) {
            20, 22 ->
                if (pendingQueue.isNotEmpty()) {
                    if (paused < Clock.System.now().toEpochMilliseconds())
                        ApiStatusEnum.BUSY
                    else
                        ApiStatusEnum.ALERT
                }
                else ApiStatusEnum.IDLE
            else -> ApiStatusEnum.ALERT
        }
    }

    fun getLastContainerResult() = lastContainerResult

    /**
     * Set the credentials. Use the apiUserId and the apiSessionId var to store the password.
     * This will soon be replaced after the first session response received.
     */
    fun setCredentials(apiUserId: Int, apiPassword: String) {
        this.apiUserId = apiUserId
        this.apiSessionId = apiPassword
    }

    /**
     * Read all pending transaction left over in the local storage into the queue. Set the first transaction id.
     * Trigger the login prompt if the apiUserId is -1.
     **/
    fun initialiseQueue(): Int {
        pendingQueue.clear()
        // add all stored pending write transactions to the queue
        val localCacheKeys = localCache.keys().toList()
        val pendingPrefix = "$CACHE_PATH_PENDING/tx-"
        for (cacheFileName in localCacheKeys) {
            if (cacheFileName.startsWith(pendingPrefix)) {
                val tx = Transaction.readStoredForId(cacheFileName.replace(pendingPrefix, "")
                    .toInt())
                // add, if it is a write transaction of this user
                if ((tx != null) && (tx.userId == apiUserId) &&
                    ((tx.type == Transaction.TxType.INSERT) ||
                            (tx.type == Transaction.TxType.UPDATE) ||
                            (tx.type == Transaction.TxType.DELETE))) {
                    pendingQueue.add(tx)
                } else {
                    // remove, if not a write transaction
                    localCache.removeItem(cacheFileName)
                }
            }
        }
        // restore the original sequence, since files may be sorted by name.
        pendingQueue.sortBy { it.transactionId }

        // get the first transactionId. That will continue to increment over the application lifetime
        transactionId = try {
            localCache.getItem("$CACHE_PATH_PENDING/tx-max").toInt()
        } catch (_: Exception) {
            42
        }
        return pendingQueue.size
    }

    /**
     * Update all api parameters received as a session response.
     */
    fun onSessionResponse(sessionResponse: String) {
        val responseElements = Codec.splitCsvRow(sessionResponse, ";")
        val apiParams = mutableMapOf<String,String>()
        for (responseElement in responseElements)
            if (responseElement.indexOf('=') > 0)
                apiParams[responseElement.split('=')[0]] = responseElement.split('=')[1]

        fun updateInt(orig: Int, new: String?) = try { new?.toInt() } catch (_: Exception) { null } ?: orig

        // Synchronisation periods.
        updateCheckPeriod = updateInt(updateCheckPeriod, apiParams["update_check_period"])
        updatePeriod = updateInt(updatePeriod, apiParams["update_period"])
        // Session management.
        keepAlivePeriod = updateInt(keepAlivePeriod, apiParams["keep_alive_period"])
        sessionLifetime = updateInt(sessionLifetime, apiParams["session_lifetime"])
        apiSessionId = apiParams["api_session_id"] ?: ""
        // Time synchronisation
        serverTimeZone = apiParams["server_timezone"] ?: ""
        val serverDateTime = apiParams["server_datetime"] ?: ""
        NoZoneDateTime.setClientToServerOffset(serverDateTime)

        welcomeMessage = (apiParams["server_welcome_message"] ?: "").replace("//", "\n")
        // User information and permissions
        val user = User.singleton()
        val apiUserCsv = apiParams["api_user"] ?: ""
        user.set(apiUserCsv)
        EventQueue.append(type = EventType.API_EVENT, name = "sessionStarted")

        // After successful authentication start the pending transactions processing
        Cron.register(this@ApiHandler, 100L)
    }

    /**
     * Add a transaction based on the tx type and parameters to the pending
     * queue. Set atFront to true, to add at front, else the new transaction is
     * appended.
     *
     * @params String type transaction type.
     * @params String tableName the table name or the list name
     * @params String record as object of strings
     * @return added transaction.
     */
    fun addNewTxToPending (txType: Transaction.TxType, tableName: String,
                           record: Map<String, String>): Transaction {
        // prepare the transaction cache. create a clone of the empty
        // transaction, set values and push it to the queue.
        transactionId++
        val tx = Transaction(
            apiHandler = this,
            transactionId = transactionId,
            type = txType,
            tableName = tableName,
            record = record
        )
        tx.userId = apiUserId
        pendingQueue.add(tx)
        tx.writeStored(CACHE_PATH_PENDING)
        logger.info("ApiHandler.addNewTxToPending",
            "#${tx.transactionId} ${tx.type} ${tx.tableName}: Pending queue ++: " + pendingQueue.size)
        return tx
    }

    /**
     * After a transaction has been processed it must be removed.
     */
    fun removeTxFromPending(tx: Transaction) {
        pendingQueue.remove(tx)
        tx.deleteStored(CACHE_PATH_PENDING)
    }

    /**
     * Check for last other write access and start reload of tables, if true.
     */
    private suspend fun updateCheck(): String {
        val response = try {
            httpClient.post(
                urlString = (config.getItem(".app.club.dilbo_server").valueCsv()) + apiUpdateCheckUri
            ) {
                parameter("lowa", apiSessionId)
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            return "ERROR: some internet connection error"
        }

        // TODO: parse the time returned and trigger an update
        return if (response.status.value == 200)
            response.bodyAsText()
        else
            "ERROR: " + response.status.toString()
     }

    /**
     * Check the queue, when the pending timer fires. If no transaction is busy,
     * send the first transaction in the queue.
     */
    override suspend fun onCronMoment () {

        if (!started) return

        // Bootstrap support: if the queue becomes empty for the first time, hide the splash Screen
        if (inBootstrap && pendingQueue.isEmpty() &&
            ViewBuilder.singleton().stage(ViewBuilder.StageType.SPLASH).isShowing) {
            Platform.runLater {
                ViewBuilder.singleton().stage(ViewBuilder.StageType.SPLASH).hide()
                Logger.singleton().resetConsole()
                inBootstrap = false
            }
        }

        // start transaction, if not busy nor enabled and a transaction is
        // pending
        val nowSeconds = Clock.System.now().epochSeconds
        if ((nowSeconds * 1000) > paused) {

            // send transactions
            if (pendingQueue.isNotEmpty()) {
                // send right away, if the container is empty
                if (container.transactions.isEmpty())
                    processNextApiContainer()
                // check whether the container needs clearing to be resent with the next API-trigger moment
                else
                    container.clearForRetry(keepAlivePeriod)
            }

            // trigger session regeneration, if due
            val regenerateDueAt = lastSessionRegenerate + (sessionLifetime * 0.9)
            if ((lastSessionRegenerate > 0) && ((nowSeconds) > regenerateDueAt)) {
                // the first session start sets the lastSessionRegenerate value.
                // Wait for this to happen before starting session regeneration
                addNewTxToPending(Transaction.TxType.SESSION, "regenerate", emptyMap())
            }

            // keep session alive
            if ((nowSeconds) > (lastSessionActivity + (keepAlivePeriod * REFRESH_SESSION_PER_KEEP_ALIVE_PERIOD)) ) {
                lastSessionActivity = nowSeconds
                addNewTxToPending (Transaction.TxType.NOP, "", mapOf("sleep" to "0"))
            }

            // schedule synchronisation check
            else if (nowSeconds > (lastUpdateCheck + updateCheckPeriod)) {
                lastUpdateCheck = nowSeconds
                updateCheck()
            }
        }
    }

    /**
     * Display a dialogue with the http connection error.
     */
    private fun showHttpsError(error: String) {
        EventQueue.append(type = EventType.API_EVENT,
                name = "httpsError", message = "Internet connection error: $error")
    }

    /**
     * Takes the pending transactions, builds a container, sends it, receives and processes the
     * server response. Returns the count of transactions which experience a temporary failure
     */
    private suspend fun processNextApiContainer() {

        if ((apiUserId < 0) && apiSessionId.isEmpty())
            return

        val timestamp = PM.start("ApiHandler.processNextApiContainer() build")
        // prepare
        val txCnt = min(pendingQueue.size, TX_COUNT_PER_CONTAINER)
        container.getEmpty()

        // add as many transactions to the container as requested.
        val nowMillis = Clock.System.now().toEpochMilliseconds()
        for (i in 0 ..< txCnt) {
            val tx = pendingQueue[i]
            tx.sentAt = nowMillis
            container.transactions += tx
        }

        val txc = container.build(apiUserId, apiSessionId)
        // send
        val sendTo = apiServerUrl + apiPostUri
        timestamp?.end()
        val timestamp2 = PM.start("ApiHandler.processNextApiContainer() send")
        val response = try {
            httpClient.submitForm (
                    url = sendTo,
                    formParameters = parameters {
                        append("txc", txc)
                    }
            )
        } catch (e: Exception) {
            if (e is CancellationException) {
                currentCoroutineContext().ensureActive()
            }
            if ((e is HttpRequestTimeoutException) ||
                (e is ConnectTimeoutException) ||
                (e is SocketTimeoutException)) {
                showHttpsError("TimeOutException.")
                logger.error("ApiHandler.processNextApiContainer",
                    "$apiServerUrl: TimeOutException.")
                handleHttpsError(ResultType.INTERNET_CONNECTION_TIMEOUT.result)
            }
            else {
                logger.error("ApiHandler.processNextApiContainer",
                    "$apiServerUrl: Connection failed.")
                showHttpsError("Exception raised during connection setup.")
                handleHttpsError(ResultType.INTERNET_CONNECTION_FAILED.result)
            }
            null
        }
        timestamp2?.end()

        if (response != null) {
            val timestamp3 = PM.start("ApiHandler.processNextApiContainer() process response")
            when (response.status.value) {
                in 200..299 -> {
                    // no error on http-level. Handle response
                    lastContainerSuccessful = true
                    container.processResponse(response.bodyAsText(Charsets.UTF_8))
                }
                in 301..303 -> {
                    // explicit server error: page moved
                    container.cResultCode =
                        ResultType.HTTP_COMMUNICATION_ERROR.result.code
                    container.cResultMessage = "Page was moved. HTTP status code: " + response.status.value
                    showHttpsError("The page was moved. Maybe a redirect from http to https. Status code: "
                            + response.status.value + ". ")
                    logger.error("ApiHandler.processNextApiContainer",
                        "$apiServerUrl: moved. Status = " + response.status.value)
                    apiServerUrl = ""
                    setCredentials(-1, "")
                    handleHttpsError(ResultType.SERVER_ERROR.result)
                    EventQueue.append(type = EventType.API_EVENT, name = "loginDo")
                }
                in 500..599 -> {
                    // explicit server error: processing failure
                    container.cResultCode =
                        ResultType.SERVER_ERROR.result.code
                    container.cResultMessage = "HTTP status code: " + response.status.value
                    showHttpsError("Server error. Status code: " + response.status.value + ".")
                    logger.error("ApiHandler.processNextApiContainer",
                        "$apiServerUrl: server error. Status = " + response.status.value)
                    handleHttpsError(ResultType.SERVER_ERROR.result)
                }
                else -> {
                    // some other http error code. Typically rare. Maybe a forced redirect to https
                    container.cResultCode =
                        ResultType.HTTP_COMMUNICATION_ERROR.result.code
                    container.cResultMessage = "HTTP status code: " + response.status.value +
                            ", response text = " + response.bodyAsText(Charsets.UTF_8)
                    showHttpsError("Undefined error @ $apiServerUrl. Status code: " + response.status.value + ".")
                    logger.error("ApiHandler.processNextApiContainer",
                        "$apiServerUrl: undefined error. Status = " + response.status.value)
                    handleHttpsError(ResultType.HTTP_COMMUNICATION_ERROR.result)
                }
            }
            timestamp3?.end()
        }
    }

    /**
     * Handle the error for a transaction container. The transactions go to the
     * failed queue.
     */
    private fun handleHttpsError (result: Container.Result) {

        // set the container result
        container.cResultCode = result.code
        container.cResultMessage = result.message
        container.cParsingError = ""
        lastContainerResult = result
        lastContainerSuccessful = false
        container.logResponseError( "ApiHandler.handleHttpsError()", result)

        // Pause the connection for some time before retry
        paused = Clock.System.now().toEpochMilliseconds() + API_PAUSE_AFTER_TIMEOUT_MILLIS
        // invalidate the container transactions and remove them to unlock the queue processing
        container.setFailedAndRemoveAllTransactions()
    }

    /**
     * Builds a container with a single SESSION start transaction, sends it, receives and processes the
     * server response. Returns an error message on all failures else an empty String.
     */
    private suspend fun processApiLogin(): String {

        if ((apiUserId < 0) && apiSessionId.isEmpty())
            return "user id or session id are missing"
        // prepare
        container.getEmpty()

        // add as many transactions to the container as requested.
        val nowMillis = Clock.System.now().toEpochMilliseconds()
        transactionId++
        val tx = Transaction(
            apiHandler = this,
            transactionId = transactionId,
            type = Transaction.TxType.SESSION,
            tableName = "start",
            sentAt = nowMillis
        )
        container.transactions += tx

        val txc = container.build(apiUserId, apiSessionId)
        // send
        val sendTo = apiServerUrl + apiPostUri
        val response = try {
            httpClient.submitForm (
                url = sendTo,
                formParameters = parameters { append("txc", txc) }
            )
        } catch (e: Exception) {
            if (e is CancellationException)
                currentCoroutineContext().ensureActive()
            return "Could not connect to $apiServerUrl: ${e.message}."
        }

        return when (response.status.value) {
            in 200..299 ->
                // no error on http-level. Handle response. This will also issue the "sessionStarted" event.
                container.processLoginResponse(response.bodyAsText(Charsets.UTF_8))
            in 301..303 ->
                // explicit server error
                "The page was moved. Maybe a redirect from http to https? HTTP Status code: " +
                        response.status.value + ". "
            else ->
                // explicit server error
                "Server error. HTTP Status code: " + response.status.value + ". "
        }
    }

    /**
     * handle credentials entry
     */
    override fun handleEvent(event: Event): Boolean {
        if ((event.type == EventType.SUBMIT_EVENT) && (event.name == "loginDone")) {
            runBlocking {
                loginResult = processApiLogin()
                if (loginResult.isNotEmpty())
                    EventQueue.append(
                        type = EventType.API_EVENT,
                        name = "login",
                        message = loginResult)
            }
            return true
        }
        return false
    }


}