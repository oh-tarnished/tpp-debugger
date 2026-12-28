package dev.tpp.debugger.engine.contract

import com.google.protobuf.DescriptorProtos.DescriptorProto
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What happens with the files that a person chooses: they may be anything. */
class ContractFilesTest {
    private val descriptors = resource("thermo.binpb")
    private val numbers = resource("thermo.link.json").decodeToString()

    private fun resource(name: String) = checkNotNull(javaClass.getResourceAsStream("/contracts/$name")) { name }.use { it.readBytes() }

    private fun problem(
        descriptors: ByteArray = this.descriptors,
        numbers: String = this.numbers,
    ): String = assertFailsWith<ContractProblem> { ProtoContract.read(descriptors, numbers.encodeToByteArray(), own = true) }.message!!

    private fun says(
        words: String,
        problem: String,
    ) = assertTrue(words in problem, "expected '$words' in: $problem")

    private fun changed(
        from: String,
        to: String,
    ): String = numbers.replaceFirst(from, to).also { check(it != numbers) { "$from is not in the file" } }

    @Test
    fun aGoodPairIsReadAndMarkedAsOwn() {
        val own = ProtoContract.read(descriptors, numbers.encodeToByteArray(), own = true)
        assertEquals("own:acme.thermo.v1.Thermometer", own.id)
        assertEquals("thermo.proto", own.source)
        assertEquals(ProtoContract.starter().config, own.config)
    }

    @Test
    fun twoServicesOfOneLinkAreOneContract() {
        val two = ProtoContract.read(resource("two.binpb"), resource("two.link.json"))
        assertEquals("Device and Thermometer", two.title)
        assertEquals(setOf(32, 33, 34, 35), two.entries.map { it.id }.toSet())
        assertEquals(5, two.config.namesDigests.size)
        assertEquals(3208786715u, two.config.schemaDigest)
    }

    @Test
    fun streamsOfRequestsAreKnownButNotOffered() {
        val shapes = ProtoContract.read(resource("shapes.binpb"), resource("shapes.link.json"))
        assertEquals(listOf("Ping", "Pull"), shapes.calls.map { it.name }.sorted())
        assertEquals(2, shapes.entries.count { it.kind == EntryKind.OTHER_STREAM })
        assertTrue(shapes.config.streamWindow > 0)
    }

    @Test
    fun emptyLargeAndSwappedFilesAreRefused() {
        says("descriptor set is empty", problem(ByteArray(0)))
        says("link.json is empty", problem(numbers = ""))
        says("larger than 4 MB", problem(ByteArray(ProtoContract.LARGEST_DESCRIPTORS + 1)))
        says("larger than 1 MB", problem(numbers = " ".repeat(ProtoContract.LARGEST_NUMBERS + 1)))
        val swapped = assertFailsWith<ContractProblem> { ProtoContract.read(numbers.encodeToByteArray(), descriptors) }
        says("swapped", swapped.message!!)
        says("cannot be read", problem(numbers.encodeToByteArray()))
    }

    @Test
    fun aBrokenLinkJsonSaysWhere() {
        says("not valid JSON", problem(numbers = numbers.dropLast(20)))
        says("too many brackets", problem(numbers = "[".repeat(500_000)))
        says("does not hold an object", problem(numbers = "[]"))
        says("\"services\" is missing", problem(numbers = changed("\"services\"", "\"other\"")))
        says("\"channel\" is 99", problem(numbers = changed("\"channel\": 1", "\"channel\": 99")))
        says("same number", problem(numbers = changed("\"id\": 33,\n          \"idempotent\"", "\"id\": 34,\n          \"idempotent\"")))
        says("does not follow", problem(numbers = numbers.replace("03f21461", "03f21462")))
        says("one digest more", problem(numbers = changed("\"00000000\",", "")))
        says("does not know", problem(numbers = numbers.replace("server_stream", "carrier_pigeon")))
    }

    @Test
    fun filesOfDifferentServicesDoNotMatch() {
        says("not from the same .proto", problem(resource("shapes.binpb")))
        val renamed = numbers.replace("ReplayReadingsResponse", "ReplayReadingsRequest")
        says("not from the same version", problem(numbers = renamed))
    }

    @Test
    fun aDescriptorSetWithoutItsImportsIsRefused() {
        val set = FileDescriptorSet.parseFrom(descriptors)
        says("--include_imports", problem(FileDescriptorSet.newBuilder().addFile(set.fileList.last()).build().toByteArray()))
        val twice = set.toBuilder().apply { getFileBuilder(fileCount - 1).apply { addMessageType(messageTypeList.first()) } }.build()
        says("does not fit together", problem(twice.toByteArray()))
    }

    @Test
    fun messagesInsideMessagesCannotFillTheMemory() {
        val levels = 5
        val file = FileDescriptorProto.newBuilder().setName("bomb.proto").setSyntax("proto3")
        for (level in 0 until levels) {
            val message = DescriptorProto.newBuilder().setName("M$level")
            if (level < levels - 1) {
                for (at in 1..200) message.addField(FieldDescriptorProto.newBuilder().setName("f$at").setNumber(at).setType(FieldDescriptorProto.Type.TYPE_MESSAGE).setLabel(FieldDescriptorProto.Label.LABEL_OPTIONAL).setTypeName(".M${level + 1}"))
            }
            file.addMessageType(message)
        }
        val files = ProtoFiles(FileDescriptorSet.newBuilder().addFile(file).build().toByteArray())
        val problem = assertFailsWith<ContractProblem> { ProtoShape(files.message("M0"), files, ProtoRules(files)) }
        says("more than 400 fields", problem.message!!)
    }

    @Test
    fun damagedFilesNeverEndTheApp() {
        val random = Random(7)
        repeat(3000) { round ->
            val set = descriptors.copyOf()
            val table = numbers.encodeToByteArray()
            repeat(1 + round % 4) {
                if (round % 2 == 0) set[random.nextInt(set.size)] = random.nextInt().toByte() else table[random.nextInt(table.size)] = random.nextInt().toByte()
            }
            try {
                ProtoContract.read(set, table, own = true)
            } catch (problem: ContractProblem) {
                assertTrue(problem.message!!.length in 10..900, problem.message)
            }
        }
    }

    @Test
    fun theDigestsAreTheOnesOfTheSpecification() {
        val hash = "5015d47b".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(ByteArray(4) + hash).take(4)
        assertEquals("3526f6df", digest.joinToString("") { "%02x".format(it) })
    }
}
