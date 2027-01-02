package com.openski.android

import android.bluetooth.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.UUID

/** GATT operations are serialised; callbacks from a replaced connection are ignored. */
class BleSensorClient(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onSample: (SensorSample) -> Unit,
    private val onReady: (Boolean) -> Unit = {},
    private val onRecorder: (RecorderStatus) -> Unit = {},
    private val onChunk: (FlashChunk?) -> Unit = {},
    private val onBattery: (Int?) -> Unit = {},
    private val onDisconnected: () -> Unit = {},
    private val onRssi: (Int) -> Unit = {},
    private val onMovement: (MovementEvent) -> Unit = {},
    private val onSkiEvent: (SkiEvent) -> Unit = {},
    private val onSkiState: (SkiState) -> Unit = {},
    private val onHeadingTurn: (HeadingTurnFrame) -> Unit = {},
    private val onMagnetometer: (MagnetometerFrame) -> Unit = {},
    /** A time-sync reply with the phone's elapsedRealtimeNanos taken in the GATT callback, before any handler hop. */
    private val onPong: (ClockPong, Long) -> Unit = { _, _ -> },
    /** Notifications and reads of the firmware update control characteristic. */
    private val onUpdate: (ByteArray) -> Unit = {},
) {
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private data class Operation(val start: (BluetoothGatt) -> Boolean, val optional: Boolean = false,
        val done: () -> Unit = {}, val rssi: Boolean=false, val mtu: Boolean=false,
        val description: String="GATT operation", var refusals: Int = 0)
    private val queue = ArrayDeque<Operation>()
    private var current: Operation? = null
    private var ready = false
    val isReady get() = ready
    private var control: BluetoothGattCharacteristic? = null
    private var updateControl: BluetoothGattCharacteristic? = null
    private var updateData: BluetoothGattCharacteristic? = null
    private var mtu = 23
    val supportsUpdate get() = updateControl != null && updateData != null
    /** Image bytes per data write: the ATT payload less the 4-byte offset, within the boot's 248-byte limit. */
    val updateBlockSize get() = minOf(mtu - 3, 248) - 4
    private val timeout = Runnable {
        if (current?.optional == true) finish(false)
        else fail("${current?.description ?: "Bluetooth connection"} timed out")
    }

    fun connect(device: BluetoothDevice) {
        disconnect()
        try {
            onStatus("Connecting to ${device.name ?: device.address}")
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            handler.postDelayed(timeout, 15_000)
        } catch (_: SecurityException) { fail("Bluetooth permission required") }
    }

    fun disconnect() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(retry)
        waitingToRetry = false
        queue.clear()
        current = null
        ready = false
        control = null
        updateControl = null
        updateData = null
        mtu = 23
        val old = gatt
        gatt = null
        try { old?.close() } catch (_: SecurityException) { /* Permission can be revoked during a connection. */ }
    }

    private fun fail(message: String) {
        Log.w("OpenSkiBLE", "${gatt?.device?.address ?: "unknown sensor"}: $message")
        disconnect()
        onStatus(message)
        onDisconnected()
    }

    private fun enqueue(operation: Operation) { queue.addLast(operation); advance() }
    private fun advance() {
        if (current != null || waitingToRetry) return
        val connection = gatt ?: return
        val next = queue.removeFirstOrNull() ?: return
        current = next
        handler.postDelayed(timeout, 10_000)
        val started = try { next.start(connection) } catch (_: SecurityException) { false }
        if (started) return
        // Refused before anything was sent, usually because the stack is still busy: try the same one again shortly
        // rather than drop the link, which ends a firmware transfer or a recording download.
        if (next.refusals++ < 50) {
            handler.removeCallbacks(timeout)
            current = null
            queue.addFirst(next)
            waitingToRetry = true
            handler.postDelayed(retry, 20)
        } else finish(false)
    }
    private var waitingToRetry = false
    private val retry = Runnable { waitingToRetry = false; advance() }
    private fun finish(success: Boolean) {
        handler.removeCallbacks(timeout)
        val operation = current ?: return
        current = null
        if (!success && !operation.optional) { fail("${operation.description} failed; retrying"); return }
        operation.done()
        advance()
    }
    private fun dispatch(connection: BluetoothGatt, action: () -> Unit) {
        handler.post { if (gatt === connection) action() }
    }

    fun writeUpdateControl(bytes: ByteArray) = writeUpdate(updateControl, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, "Update control")
    fun writeUpdateData(bytes: ByteArray) = writeUpdate(updateData, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE, UPDATE_DATA_OPERATION)
    /** Blocks queued before a rewind would only be refused by the boot. */
    fun dropQueuedUpdateData() { queue.removeAll { it.description == UPDATE_DATA_OPERATION } }

    private fun writeUpdate(characteristic: BluetoothGattCharacteristic?, bytes: ByteArray, type: Int, name: String): Boolean {
        if (characteristic == null || !ready) return false
        enqueue(Operation({ connection ->
            try {
                @Suppress("DEPRECATION")
                characteristic.value = bytes
                characteristic.writeType = type
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(characteristic)
            } catch (_: SecurityException) { false }
        // A firmware block that fails is only a gap: the boot asks for it again. Dropping the link would not be.
        }, optional = name == UPDATE_DATA_OPERATION, description = name))
        return true
    }

    fun readUpdateInfo() {
        val characteristic = updateControl ?: return
        enqueue(Operation({ try { it.readCharacteristic(characteristic) } catch (_: SecurityException) { false } },
            optional = true, description = "Update info"))
    }

    fun command(opcode: Int, offset: Int = 0): Boolean {
        val characteristic = control ?: return false
        if (!ready) return false
        val bytes = RecorderCommand.bytes(opcode, offset)
        enqueue(Operation({ connection ->
            try {
            @Suppress("DEPRECATION")
            characteristic.value = bytes
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            connection.writeCharacteristic(characteristic)
            } catch (_: SecurityException) { false }
        }))
        return true
    }

    /**
     * Sends a time-sync ping (opcode 09). [onSend] receives elapsedRealtimeNanos taken just before the write is
     * issued (the queued operation starts when earlier GATT operations have finished). A failed ping never drops the link.
     */
    fun ping(token: Int, onSend: (Long) -> Unit): Boolean {
        val characteristic = control ?: return false
        if (!ready) return false
        val bytes = RecorderCommand.timeSync(token)
        enqueue(Operation({ connection ->
            try {
                @Suppress("DEPRECATION")
                characteristic.value = bytes
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                onSend(SystemClock.elapsedRealtimeNanos())
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(characteristic)
            } catch (_: SecurityException) { false }
        }, optional = true, description = "Time sync ping"))
        return true
    }

    /** Asks for a shorter connection interval (high) while a ping burst runs, then back to the default (balanced). */
    fun setHighPriority(high: Boolean) {
        applyPriority(high || bulkTransfer)
    }

    /** A flash download needs the short interval throughout: the sensor sends a block every 10 ms, and on the
     *  balanced interval blocks are lost. While held, a ping burst ending cannot lower the priority. */
    fun holdHighPriority(hold: Boolean) {
        bulkTransfer = hold
        applyPriority(hold)
    }

    private var bulkTransfer = false

    private fun applyPriority(high: Boolean) {
        val connection = gatt ?: return
        try {
            connection.requestConnectionPriority(if (high) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
        } catch (_: SecurityException) { /* Permission can be revoked during a connection. */ }
    }

    fun pollRssi() {
        if(!ready || current!=null || queue.isNotEmpty()) return
        enqueue(Operation({ try { it.readRemoteRssi() } catch(_: SecurityException) { false } },optional=true,rssi=true))
    }

    private fun subscribe(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, optional: Boolean = false,
        done: () -> Unit = {}) {
        val descriptor = characteristic.getDescriptor(CCCD_UUID)
        val enabled = try { connection.setCharacteristicNotification(characteristic, true) } catch (_: SecurityException) { false }
        if (descriptor == null || !enabled) {
            fail("Notification subscription unavailable; retrying")
            return
        }
        enqueue(Operation({ g ->
            try {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
            } catch (_: SecurityException) { false }
        }, optional = optional, done = done, description="Subscribe ${characteristic.uuid}"))
    }

    private fun receive(characteristic: BluetoothGattCharacteristic, bytes: ByteArray, receivedNs: Long = SystemClock.elapsedRealtimeNanos()) {
        when (characteristic.uuid) {
            LIVE_UUID -> SensorSample.decode(bytes)?.let(onSample)
            CONTROL_UUID ->
                if (ClockPong.isTimeSyncReply(bytes)) ClockPong.decode(bytes)?.let { onPong(it, receivedNs) }
                else RecorderStatus.decode(bytes)?.let(onRecorder)
            DATA_UUID -> onChunk(FlashChunk.decode(bytes))
            MOVEMENT_UUID -> when (val frame = MotionFrames.decode(bytes)) {
                is MovementEvent -> onMovement(frame)
                is SkiEvent -> onSkiEvent(frame)
                is SkiState -> onSkiState(frame)
                is HeadingTurnFrame -> onHeadingTurn(frame)
                is MagnetometerFrame -> onMagnetometer(frame)
                null -> Unit
            }
            UPDATE_CONTROL_UUID -> onUpdate(bytes)
            BATTERY_UUID -> onBattery(bytes.firstOrNull()?.toInt()?.and(255)?.takeIf { it <= 100 })
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) = dispatch(g) {
            if(status==BluetoothGatt.GATT_SUCCESS) onRssi(rssi)
            if(current?.rssi==true) finish(status==BluetoothGatt.GATT_SUCCESS)
        }
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) = dispatch(g) {
            Log.i("OpenSkiBLE","${g.device.address}: connection status=$status state=$state")
            if (status != BluetoothGatt.GATT_SUCCESS) { fail("Connection failed ($status)"); return@dispatch }
            if (state == BluetoothProfile.STATE_CONNECTED) {
                handler.removeCallbacks(timeout)
                onStatus("Connected; discovering service")
                enqueue(Operation({ try { it.discoverServices() } catch (_: SecurityException) { false } }))
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) fail("Disconnected")
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = dispatch(g) {
            finish(status == BluetoothGatt.GATT_SUCCESS)
            if (gatt !== g) return@dispatch
            val service = g.getService(SERVICE_UUID)
            val live = service?.getCharacteristic(LIVE_UUID)
            if (live == null) { fail("OpenSki service not found"); return@dispatch }
            control = service.getCharacteristic(CONTROL_UUID)
            val data = service.getCharacteristic(DATA_UUID)
            val hasRecorder = control != null && data != null
            if (!hasRecorder) control = null
            onBattery(null)
            // Queue every subscription before announcing readiness.
            if (hasRecorder) {
                subscribe(g, control!!)
                if (gatt !== g) return@dispatch
                subscribe(g, data!!)
                if (gatt !== g) return@dispatch
            }
            // Older firmware has no movement characteristic, and a failed subscription must not drop the link.
            service.getCharacteristic(MOVEMENT_UUID)?.let { subscribe(g, it, optional = true) }
            if (gatt !== g) return@dispatch
            updateControl = service.getCharacteristic(UPDATE_CONTROL_UUID)
            updateData = service.getCharacteristic(UPDATE_DATA_UUID)
            updateControl?.let { subscribe(g, it, optional = true) }
            if (gatt !== g) return@dispatch
            val battery = g.getService(BATTERY_SERVICE_UUID)?.getCharacteristic(BATTERY_UUID)
            if (battery != null) enqueue(Operation({ try { it.readCharacteristic(battery) } catch (_: SecurityException) { false } }, optional = true))
            // Negotiate before readiness so recorder commands cannot overtake MTU negotiation.
            enqueue(Operation({ try { it.requestMtu(247) } catch (_: SecurityException) { false } }, optional = true,mtu=true,description="MTU negotiation"))
            subscribe(g, live) {
                ready = true
                onStatus("Live stream ready")
                onReady(hasRecorder)
            }
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = dispatch(g) {
            finish(status == BluetoothGatt.GATT_SUCCESS)
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = dispatch(g) {
            finish(status == BluetoothGatt.GATT_SUCCESS)
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = dispatch(g) {
            Log.i("OpenSkiBLE","${g.device.address}: MTU=$mtu status=$status")
            // Android can report an MTU change independently of our queued request.
            // It must not complete service discovery or a descriptor/characteristic write.
            if (status == BluetoothGatt.GATT_SUCCESS) this@BleSensorClient.mtu = mtu
            if(current?.mtu==true) finish(status==BluetoothGatt.GATT_SUCCESS)
        }
        @Deprecated("Required below API 33")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = dispatch(g) {
            @Suppress("DEPRECATION")
            if (status == BluetoothGatt.GATT_SUCCESS) receive(c, c.value ?: byteArrayOf())
            finish(status == BluetoothGatt.GATT_SUCCESS)
        }
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) = dispatch(g) {
            if (status == BluetoothGatt.GATT_SUCCESS) receive(c, value)
            finish(status == BluetoothGatt.GATT_SUCCESS)
        }
        @Deprecated("Required below API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val bytes = c.value?.copyOf() ?: return
            val receivedNs = SystemClock.elapsedRealtimeNanos()
            dispatch(g) { receive(c, bytes, receivedNs) }
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val bytes = value.copyOf()
            val receivedNs = SystemClock.elapsedRealtimeNanos()
            dispatch(g) { receive(c, bytes, receivedNs) }
        }
    }
    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810001")
        private val LIVE_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810002")
        private val CONTROL_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810004")
        private val DATA_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810005")
        private val MOVEMENT_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810006")
        private const val UPDATE_DATA_OPERATION = "Update data"
        private val UPDATE_CONTROL_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810007")
        private val UPDATE_DATA_UUID = UUID.fromString("b1e7a100-3c31-4d59-a2c8-1e9f2f810008")
        private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val BATTERY_SERVICE_UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        private val BATTERY_UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    }
}
