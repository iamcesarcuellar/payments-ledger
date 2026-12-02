package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Where a webhook may go: never inside (ADR 170). An address inside a network (private, loopback, link-local, shared,
 * multicast, reserved, for documentation, or a cloud's metadata service, which lives at a link-local or private address),
 * or a name that resolves to one, is refused when a destination is created, and again before each attempt, on the
 * addresses the name resolves to then: the attempt connects only to those, so a name that resolved outside when it was
 * checked cannot take the request inside. A name that does not resolve is refused as well, so the answer at creation
 * does not tell an inside name from a name nobody knows. A local stack names the receivers inside it that it calls (the
 * simulator's test receiver, the tests' own): naming any outside a local stack or the tests stops the service from
 * starting.
 */
public final class DestinationPolicy {

    /** Finds the addresses of a host: the system's resolver, or one of the tests'. */
    @FunctionalInterface
    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /** An attempt whose host is, or resolves, inside: it ends unreachable, as an unknown host would. */
    public static final class Refused extends UnknownHostException {

        private static final long serialVersionUID = 1L;

        Refused(String host) {
            super("The destination " + host + " is not one webhooks are sent to");
        }
    }

    private final Set<String> named;
    private final Resolver resolver;

    public DestinationPolicy(Collection<String> named, String environment) {
        this(named, environment, InetAddress::getAllByName);
    }

    public DestinationPolicy(Collection<String> named, String environment, Resolver resolver) {
        this.named = named.stream().map(DestinationPolicy::host).collect(Collectors.toUnmodifiableSet());
        if (!this.named.isEmpty() && !ExampleSecretsGuard.examplesAllowed(environment)) {
            throw new IllegalStateException("ledger.webhooks.internal-receivers names receivers inside the network, "
                    + "which only a local stack or the tests may do (" + ExampleSecretsGuard.ENVIRONMENT
                    + " is not local): leave it empty.");
        }
        this.resolver = resolver;
    }

    /** Whether a destination may be created at this address. */
    public boolean allows(URI address) {
        String host = host(address.getHost());
        if (named.contains(host)) {
            return true;
        }
        try {
            return outside(resolver.resolve(host));
        } catch (UnknownHostException unknown) {
            return false;
        }
    }

    /** The addresses an attempt may connect to: every address of the host, when none is inside. */
    public InetAddress[] resolve(String host) throws UnknownHostException {
        String name = host(host);
        InetAddress[] addresses = resolver.resolve(name);
        if (named.contains(name) || outside(addresses)) {
            return addresses;
        }
        throw new Refused(name);
    }

    private static boolean outside(InetAddress[] addresses) {
        if (addresses.length == 0) {
            return false;
        }
        for (InetAddress address : addresses) {
            if (inside(address)) {
                return false;
            }
        }
        return true;
    }

    /** Whether an address is one no webhook goes to. */
    public static boolean inside(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            return inside4(bytes, 0);
        }
        if (address instanceof Inet6Address) {
            return inside6(bytes);
        }
        return true;
    }

    private static boolean inside4(byte[] bytes, int at) {
        int a = bytes[at] & 0xff;
        int b = bytes[at + 1] & 0xff;
        int c = bytes[at + 2] & 0xff;
        return a == 0 // this network
                || a == 10 // private
                || (a == 100 && b >= 64 && b <= 127) // shared, carrier-grade NAT; a cloud's metadata at 100.100.100.200
                || a == 127 // loopback
                || (a == 169 && b == 254) // link-local; the clouds' metadata at 169.254.169.254
                || (a == 172 && b >= 16 && b <= 31) // private
                || (a == 192 && b == 0 && (c == 0 || c == 2)) // protocol assignments; documentation
                || (a == 192 && b == 88 && c == 99) // the former relay of 6to4
                || (a == 192 && b == 168) // private
                || (a == 198 && (b == 18 || b == 19)) // benchmarking
                || (a == 198 && b == 51 && c == 100) // documentation
                || (a == 203 && b == 0 && c == 113) // documentation
                || a >= 224; // multicast, reserved and broadcast
    }

    private static boolean inside6(byte[] bytes) {
        int first = ((bytes[0] & 0xff) << 8) | (bytes[1] & 0xff);
        int second = ((bytes[2] & 0xff) << 8) | (bytes[3] & 0xff);
        boolean zeroes = true;
        for (int index = 0; index < 10; index++) {
            zeroes &= bytes[index] == 0;
        }
        if (zeroes && ((bytes[10] == 0 && bytes[11] == 0) || (bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff))) {
            return true; // compatible with, or mapped from, an IPv4 address
        }
        if (first == 0x0064 && second == 0xff9b) {
            return inside4(bytes, 12) || bytes[4] != 0 || bytes[5] != 0; // translated to IPv4, or for local use
        }
        if (first == 0x2002) {
            return inside4(bytes, 2); // 6to4 carries its IPv4 address
        }
        return (first & 0xfe00) == 0xfc00 // unique local; a cloud's metadata at fd00:ec2::254
                || (first & 0xffc0) == 0xfe80 // link-local
                || (first & 0xffc0) == 0xfec0 // the former site-local
                || (first & 0xff00) == 0xff00 // multicast
                || (first == 0x0100 && second == 0 && bytes[4] == 0 && bytes[5] == 0 && bytes[6] == 0 && bytes[7] == 0)
                || (first == 0x2001 && second < 0x0200) // protocol assignments, Teredo among them
                || (first == 0x2001 && second == 0x0db8) // documentation
                || first == 0; // the rest of ::/16, reserved
    }

    private static String host(String host) {
        String name = host == null ? "" : host.strip().toLowerCase(Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) {
            name = name.substring(1, name.length() - 1);
        }
        return name.endsWith(".") ? name.substring(0, name.length() - 1) : name;
    }
}
