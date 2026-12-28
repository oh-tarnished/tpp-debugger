package dev.tpp.link.udp

import dev.tpp.link.LinkOptions
import java.net.InetSocketAddress

private const val DEFAULT_UNIT_SIZE = 1200

/**
 * What a program chooses about a link over UDP; every value has a default that suits a program on a network.
 *
 * @property local the address that [Udp.connect] binds: by default every address of the host and a port that the
 *   system chooses, which a peer cannot know, so a device that is to be found gives its port. [Udp.use] ignores it,
 *   because the channel is already bound
 * @property unitSize the unit size: the largest datagram this side sends, [MIN_UNIT_SIZE]..[MAX_UNIT_SIZE] (spec 4.5);
 *   a value outside is [dev.tpp.link.LinkUnsupported]. The default of 1200 fits one IPv6 datagram of the minimum MTU
 * @property link the clock, the nonces and the buffers of the link
 */
public class UdpOptions(
    public val local: InetSocketAddress = InetSocketAddress(0),
    public val unitSize: Int = DEFAULT_UNIT_SIZE,
    public val link: LinkOptions = LinkOptions(),
)
