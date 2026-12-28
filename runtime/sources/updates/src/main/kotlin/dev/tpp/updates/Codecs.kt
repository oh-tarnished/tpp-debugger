package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.link.adapters.protobuf.protoCodec
import tpp.updates.v1.link.UpdatesLink
import tpp.updates.v1.link.UpdatesLinkCodecs
import tpp.updates.v1.link.UpdatesService

/** The service object of the proto with every payload a protobuf `DynamicMessage`. */
internal typealias Service =
    UpdatesService<
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
        DynamicMessage,
    >

private fun codec(
    type: String,
    bound: Int,
) = protoCodec(DynamicMessage.getDefaultInstance(Schema.type(type)), bound)

private fun toDevice(type: String) = codec(type, UpdatesLink.DEVICE_TO_HOST_MAX_SIZE)

private fun toHost(type: String) = codec(type, UpdatesLink.HOST_TO_DEVICE_MAX_SIZE)

/**
 * The 18 codecs: protobuf-java `DynamicMessage` over the adapter of link/adapters/protobuf, each with the generated
 * bound of the
 * side that sends the type (requests: the host; responses and the two topics: the device).
 */
internal fun updatesCodecs() =
    UpdatesLinkCodecs(
        toHost("InspectUpdateStatusRequest"),
        toDevice("InspectUpdateStatusResponse"),
        toHost("OfferUpdateRequest"),
        toDevice("OfferUpdateResponse"),
        toHost("UploadImageRequest"),
        toDevice("UploadImageResponse"),
        toHost("ApplyUpdateRequest"),
        toDevice("ApplyUpdateResponse"),
        toHost("ConfirmUpdateRequest"),
        toDevice("ConfirmUpdateResponse"),
        toHost("RevertUpdateRequest"),
        toDevice("RevertUpdateResponse"),
        toHost("CancelUpdateRequest"),
        toDevice("CancelUpdateResponse"),
        toHost("ReplayUpdateAttemptsRequest"),
        toDevice("ReplayUpdateAttemptsResponse"),
        toDevice("PublishUpdateProgressRequest"),
        toDevice("PublishUpdateEventRequest"),
    )
