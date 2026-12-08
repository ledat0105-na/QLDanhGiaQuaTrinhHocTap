package vn.quanlythuctap.server;

import java.io.IOException;
import java.io.ObjectInputFilter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.RMIServerSocketFactory;
import java.rmi.server.UnicastRemoteObject;
import vn.quanlythuctap.api.InternshipRemote;

public final class RmiEndpoint implements AutoCloseable {
    private final Registry registry;
    private final InternshipRemote controller;

    public RmiEndpoint(InternshipRemote controller, int registryPort, int servicePort) throws RemoteException {
        this.controller = controller;
        if (registryPort == servicePort) throw new IllegalArgumentException("Hai cổng RMI phải khác nhau.");
        System.setProperty("java.rmi.server.hostname", "127.0.0.1");
        System.setProperty("java.rmi.server.useCodebaseOnly", "true");
        RMIServerSocketFactory loopback = new LoopbackSockets();
        registry = LocateRegistry.createRegistry(registryPort, null, loopback);
        try {
            ObjectInputFilter filter = info -> {
                if (info.depth() > 8 || info.references() > 256 || info.streamBytes() > 512_000)
                    return ObjectInputFilter.Status.REJECTED;
                Class<?> type = info.serialClass();
                if (type == null) return ObjectInputFilter.Status.UNDECIDED;
                boolean criteriaArray = type.isArray()
                        && type.getComponentType() == InternshipRemote.CriterionDraft.class;
                long maxArrayLength = criteriaArray ? 25 : type == char[].class ? 128 : 0;
                if (info.arrayLength() >= 0 && info.arrayLength() > maxArrayLength)
                    return ObjectInputFilter.Status.REJECTED;
                boolean allowed = type == String.class || type == char[].class || criteriaArray
                        || type == InternshipRemote.RoundDraft.class
                        || type == InternshipRemote.CriterionDraft.class
                        || type == InternshipRemote.EligibilityDraft.class;
                return allowed ? ObjectInputFilter.Status.ALLOWED : ObjectInputFilter.Status.REJECTED;
            };
            var stub = UnicastRemoteObject.exportObject(controller, servicePort, null, loopback, filter);
            registry.rebind(InternshipRemote.NAME, stub);
        } catch (RemoteException | RuntimeException e) {
            close();
            throw e;
        }
    }

    @Override public void close() {
        try { UnicastRemoteObject.unexportObject(controller, true); } catch (RemoteException ignored) {}
        try { UnicastRemoteObject.unexportObject(registry, true); } catch (RemoteException ignored) {}
    }

    private static final class LoopbackSockets implements RMIServerSocketFactory {
        @Override public ServerSocket createServerSocket(int port) throws IOException {
            return new ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"));
        }
    }
}
