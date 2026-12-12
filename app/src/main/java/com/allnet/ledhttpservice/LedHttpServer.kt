package com.allnet.ledhttpservice

import fi.iki.elonen.NanoHTTPD

/**
 * NanoHTTPD implementation for the LED control API.
 */
class LedHttpServer(port: Int) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val params = session.parms

        return when {
            uri == "/health" -> jsonResponse("""{"success": true}""")

            uri == "/status" -> {
                val desired = LedController.getDesiredMode()
                val lastApplied = LedController.getLastAppliedMode()
                val pending = LedController.isPending()
                val deviceName = SettingsManager.getDeviceName()
                val port = LedService.activePort
                jsonResponse("""{
                    "success": true,
                    "service": "led-http-service",
                    "deviceName": "$deviceName",
                    "port": $port,
                    "desiredMode": "$desired",
                    "lastAppliedMode": "$lastApplied",
                    "pending": $pending
                }""".trimIndent())
            }

            uri == "/wake" -> {
                WakeHelper.wakeDevice()
                jsonResponse("""{"success": true, "action": "wake"}""")
            }

            uri.startsWith("/led") -> handleLedCommand(uri, params)

            uri == "/modes" -> {
                val modes = LedController.getAvailableModes().joinToString("\", \"")
                jsonResponse("""{"modes": ["$modes"]}""")
            }

            uri == "/help" -> jsonResponse("""{
                "endpoints": [
                    "/health",
                    "/status",
                    "/wake",
                    "/led?mode={name}&wake={true|false}",
                    "/led/{name}?wake={true|false}",
                    "/modes",
                    "/help"
                ]
            }""")

            uri == "/" -> generateHtmlDashboard()

            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found")
        }
    }

    private fun handleLedCommand(uri: String, params: Map<String, String>): Response {
        val rawModeFromPath = uri.substringAfter("/led/").takeIf { it.isNotEmpty() && !it.contains("/") }
        val input = params["mode"] ?: rawModeFromPath

        if (input.isNullOrBlank()) {
            return jsonResponse("""{"success": false, "message": "Missing 'mode' parameter"}""", Response.Status.BAD_REQUEST)
        }

        val wakeParam = params["wake"]

        return when (val result = LedController.setLed(input, wakeParam)) {
            is SetLedResult.InvalidWake -> {
                jsonResponse("""{"success": false, "message": "Invalid 'wake' parameter value"}""", Response.Status.BAD_REQUEST)
            }
            is SetLedResult.InvalidMode -> {
                jsonResponse("""{"success": false, "message": "Invalid 'mode' parameter: $input"}""", Response.Status.BAD_REQUEST)
            }
            is SetLedResult.Success -> {
                val status = if (result.pending) Response.Status.ACCEPTED else Response.Status.OK
                jsonResponse("""{"success": true, "mode": "${result.mode}", "pending": ${result.pending}}""", status)
            }
            is SetLedResult.ExecutionFailed -> {
                jsonResponse("""{"success": false, "message": "${result.message}"}""", Response.Status.INTERNAL_ERROR)
            }
        }
    }

    private fun generateHtmlDashboard(): Response {
        val desired = LedController.getDesiredMode()
        val lastApplied = LedController.getLastAppliedMode()
        val pending = LedController.isPending()
        val deviceName = SettingsManager.getDeviceName()

        val modeLinks = LedController.getAvailableModes().joinToString("<br>") { mode ->
            "<a href='/led/$mode' style='font-size: 1.1em; text-decoration: none; color: #007bff;'>$mode</a> " +
            "(<a href='/led/$mode?wake=true' style='font-size: 0.9em; text-decoration: none; color: #28a745;'>+wake</a>)"
        }

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
                <title>$deviceName</title>
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <style>
                    body { font-family: sans-serif; padding: 20px; line-height: 1.6; }
                    .container { max-width: 600px; margin: auto; }
                    h1 { color: #333; }
                    .status-box { background: #f8f9fa; border: 1px solid #e9ecef; padding: 15px; border-radius: 8px; margin-bottom: 20px; }
                    .modes { columns: 2; -webkit-columns: 2; -moz-columns: 2; }
                </style>
            </head>
            <body>
                <div class="container">
                    <h1>$deviceName</h1>
                    <div class="status-box">
                        <p><strong>Desired Mode:</strong> $desired</p>
                        <p><strong>Last Applied Mode:</strong> $lastApplied</p>
                        <p><strong>Pending Application:</strong> $pending</p>
                        <p><a href="/status">View JSON Status</a></p>
                    </div>
                    <h2>Modes</h2>
                    <div class="modes">
                        $modeLinks
                    </div>
                    <hr>
                    <p><a href="/wake">Wake Device</a></p>
                </div>
            </body>
            </html>
        """.trimIndent()

        return newFixedLengthResponse(Response.Status.OK, "text/html", html)
    }

    private fun jsonResponse(json: String, status: Response.IStatus = Response.Status.OK): Response {
        return newFixedLengthResponse(status, "application/json", json)
    }
}
