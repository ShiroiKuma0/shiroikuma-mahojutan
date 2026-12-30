package dev.spiegl.flyingcarpet

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.ByteBuffer

// v10+: file contents are protected by the Noise transport (see Noise.kt), which wraps the
// whole connection, so chunks are sent as raw bytes here — no application-level encryption.
suspend fun TransferLane.sendFile(
    file: FileToSend,
    fileStream: InputStream,
    filePath: String,
    moreFiles: Boolean,
) {
    val start = System.currentTimeMillis()
    outputText(str(R.string.main_file_size, makeSizeReadable(file.size)))
    val wireName = sendFileDetails(file, filePath)
    if (peerIsFork) {
        // Fork-only (version-guarded in confirmVersion): the other device says what it has, and
        // the choice is made HERE, where the user who picked the files is. Upstream skips an
        // identical file silently and renames a differing one without asking.
        val sendAs = resolveConflictSending(file, wireName, moreFiles) ?: run {
            outputText(str(R.string.main_skip_peer_has))
            return
        }
        if (sendAs != wireName) {
            outputText(str(R.string.main_sending_as, sendAs))
        }
    } else {
        val needTransfer = checkForFileSending(file)
        if (!needTransfer) {
            outputText(str(R.string.main_recipient_has))
            return
        }
    }
    var bytesLeft = file.size
    val buffer = ByteArray(chunkSize)
    progressDetailsMut.postValue(progressDetails(0, file.size, 0.0))
    totals?.snapshot(0, file.size)?.let { (pct, text) ->
        totalProgressBarMut.postValue(pct)
        progressTotalDetailsMut.postValue(text)
    }
    // Throttled: at 1 MB a chunk a fast link would redraw this dozens of times a second, and it is
    // a line of text a human is reading.
    var lastDetails = 0L
    val rateWindow = RateWindow()
    // The clock for the *rate*, as opposed to `start`, which has been running since this function
    // was entered. The file-conflict exchange sits between them, and when the peer already has the
    // file both ends hash it end to end first -- tens of seconds on a multi-gigabyte file with not
    // a byte moving. Matches transfer_start in core/src/{sending,receiving}.rs.
    val transferStart = System.currentTimeMillis()
    while (bytesLeft > 0) {
        val bytesRead = withContext(Dispatchers.IO) {
            fileStream.read(buffer)
        }
        if (bytesRead == -1) {
            // Not a break: the end-of-file marker below would make the peer keep the stump under
            // the real name, and both sides would call it complete.
            throw Exception(str(R.string.main_unexpected_eof))
        }

        bytesLeft -= bytesRead
        sendChunk(buffer.sliceArray(0 until bytesRead))
        val percentDone = ((file.size - bytesLeft).toDouble() / file.size) * 100
        progressBarMut.postValue(percentDone.toInt())
        val now = System.currentTimeMillis()
        if (now - lastDetails >= 250) {
            lastDetails = now
            val done = file.size - bytesLeft
            val (dataLine, clockLine) = progressDetailsParts(
                done, file.size, (now - transferStart) / 1000.0, rateWindow.sample(done))
            progressDetailsMut.postValue("$dataLine\n$clockLine")
            totals?.snapshot(done, file.size)?.let { (pct, text) ->
                totalProgressBarMut.postValue(pct)
                progressTotalDetailsMut.postValue(text)
            }
        }
    }

    // send chunkSize of 0 to signal end of transfer
    withContext(Dispatchers.IO) {
        outputStream.write(zero)
    }
    progressBarMut.postValue(100)

    totals?.let { t ->
        t.bytesDone += file.size
        val (pct, text) = t.snapshot(0, 0)
        totalProgressBarMut.postValue(pct)
        progressTotalDetailsMut.postValue(text)
    }

    // listen for receiving end to confirm that they have everything
    readNBytes(8, inputStream)

    // stats
    progressBarMut.postValue(100)
    val end = System.currentTimeMillis()
    // Data phase, not the whole call: the wait for a file-conflict answer is a human wait and does
    // not belong in a transfer time. Matches core/src/{sending,receiving}.rs.
    val seconds = (end - transferStart) / 1000.0
    outputText(str(R.string.main_sending_took, formatTime(seconds)))
    val megabits = 8 * (file.size / 1_000_000.0)
    val mbps = megabits / ((end - transferStart) / 1000.0)
    // MB/s first; see the matching line in core/src/receiving.rs.
    val mbytesPerSec = (file.size / 1_000_000.0) / ((end - transferStart) / 1000.0)
    outputText(str(R.string.main_speed, mbytesPerSec, mbps))

    // write double confirmation
    withContext(Dispatchers.IO) {
        outputStream.write(one)
    }
}

private fun TransferLane.sendChunk(chunk: ByteArray) {
    // length-prefixed raw bytes; confidentiality/integrity come from the Noise transport
    outputStream.write(longToBigEndianBytes(chunk.size.toLong()))
    outputStream.write(chunk)
}

/** Sends the header and returns the relative name the peer will see -- which is not `path`:
 *  that is the folder part, empty for individually picked files. Handing it back is the only way
 *  the conflict question can name the file the peer is actually talking about (白い熊, 2026-08-09:
 *  the dialog asked about "" and offered to rename it to " (copy)"). */
private fun TransferLane.sendFileDetails(file: FileToSend, path: String): String {
    // send size of filename
    if (file.name == null) {
        throw Exception(str(R.string.main_err_no_filename))
    }
    val fullPath = path +
            if (path != "") { "/" } else { "" } +
            file.name!!
    val filenameBytes = fullPath.encodeToByteArray()
    val filenameSize = longToBigEndianBytes(filenameBytes.size.toLong())
    outputStream.write(filenameSize)
    // send filename
    outputStream.write(filenameBytes)
    // send file size
    outputStream.write(longToBigEndianBytes(file.size))
    return fullPath
}


/**
 * The fork's file-conflict exchange, sending half. The wire format is documented in
 * core/src/sending.rs (resolve_conflict); the two must stay in step.
 *
 * Returns the name to send the file under, or null to skip it.
 *
 * The wire is the same whether the answer came from a dialog or from a standing "apply to all":
 * the sticky rule is remembered on this side only, so a peer running an older build of the fork
 * still understands every file of the transfer.
 */
private suspend fun TransferLane.resolveConflictSending(
    file: FileToSend,
    filePath: String,
    moreFiles: Boolean,
): String? {
    val status = withContext(Dispatchers.IO) {
        ByteBuffer.wrap(readNBytes(8, inputStream)).long
    }
    if (status == 0L) {
        return filePath
    }
    val identical = if (status == 1L) {
        withContext(Dispatchers.IO) {
            outputStream.write(hashFile(file.uri))
            ByteBuffer.wrap(readNBytes(8, inputStream)).long == 1L
        }
    } else {
        false
    }
    outputText(
        if (identical) str(R.string.main_peer_has_identical, filePath) else str(R.string.main_peer_has_different, filePath)
    )
    val choice = conflictRule?.let { rule ->
        // Already answered for the whole transfer: don't ask again, just say what is being done.
        outputText(str(R.string.main_rule_this_too, rule.label))
        rule.apply(filePath)
    } ?: run {
        val answer = askAboutExistingFile(filePath, identical, moreFiles)
        if (answer.applyToAll) {
            val rule = ConflictRule.of(answer.choice)
            conflictRule = rule
            outputText(str(R.string.main_rule_all, rule.label))
            // Through the rule even for this first file: a rename that is to be repeated takes its
            // name from suggestRename(), not from a box the dialog never showed.
            rule.apply(filePath)
        } else {
            answer.choice
        }
    }
    return when (choice) {
        is FileConflictChoice.Skip -> {
            withContext(Dispatchers.IO) { outputStream.write(zero) }
            null
        }
        is FileConflictChoice.Overwrite -> {
            withContext(Dispatchers.IO) { outputStream.write(longToBigEndianBytes(1)) }
            filePath
        }
        is FileConflictChoice.Rename -> {
            val name = choice.newName.ifBlank { filePath }
            withContext(Dispatchers.IO) {
                outputStream.write(longToBigEndianBytes(2))
                val bytes = name.toByteArray(Charsets.UTF_8)
                outputStream.write(longToBigEndianBytes(bytes.size.toLong()))
                outputStream.write(bytes)
            }
            name
        }
    }
}

private fun TransferLane.checkForFileSending(file: FileToSend): Boolean {
    // we've sent the file details already, so need to wait for receiving end to tell us if they
    // have a file by that name and size. if so, hash and send. if not, proceed with transfer.
    val hasFileBytes = readNBytes(8, inputStream)
    val hasFile = ByteBuffer.wrap(hasFileBytes).long == 1L
    return if (hasFile) {
        val localHash = hashFile(file.uri)
        outputStream.write(localHash)

        // if receiving end's copy of the file doesn't match, we need to do the transfer, so we return true
        // if they do match, we return false to indicate that we don't need to do the transfer
        val hashesMatchBytes = readNBytes(8, inputStream)
        val hashesMatch = ByteBuffer.wrap(hashesMatchBytes).long == 1L
        !hashesMatch
    } else {
        true
    }
}
