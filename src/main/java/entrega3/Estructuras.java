package entrega3;

import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;

/**
 * Estado compartido del servidor.
 *
 * Esta clase está muy comentada porque forma parte de la defensa PSP:
 * - qué estructura compartida usamos,
 * - por qué synchronized,
 * - por qué devolvemos copia en getUsuariosCopia().
 */
public class Estructuras {

    private static final Map<String, InetSocketAddress> usuarios = new HashMap<>();

    public static synchronized void addUsuario(String nombre, InetSocketAddress dir) {
        usuarios.put(nombre, dir);
    }

    public static synchronized void removeUsuario(String nombre) {
        usuarios.remove(nombre);
    }

    /**
     * Punto clave de examen:
     * Devolvemos copia para no exponer el mapa interno real.
     *
     * Si devolviéramos "usuarios" directamente y otro hilo lo modifica mientras
     * se itera, puede aparecer ConcurrentModificationException.
     */
    public static synchronized Map<String, InetSocketAddress> getUsuariosCopia() {
        // VERSIÓN INCORRECTA (se deja comentada por trazabilidad de cambios):
        // return usuarios;

        // VERSIÓN CORRECTA:
        return new HashMap<>(usuarios);
    }

    public static synchronized String buscarPorDireccion(InetSocketAddress dir) {
        for (Map.Entry<String, InetSocketAddress> entry : usuarios.entrySet()) {
            if (entry.getValue().equals(dir)) {
                return entry.getKey();
            }
        }
        return null;
    }

    public static synchronized InetSocketAddress getDireccionUsuario(String nombre) {
        return usuarios.get(nombre);
    }

    public static synchronized boolean existeUsuario(String nombre) {
        return usuarios.containsKey(nombre);
    }

    /**
     * Busca por formato texto "ip:puerto" para comando @whois#ip:puerto.
     */
    public static synchronized String buscarPorIpPuerto(String ipPuerto) {
        for (Map.Entry<String, InetSocketAddress> entry : usuarios.entrySet()) {
            String valor = entry.getValue().getAddress().getHostAddress() + ":" + entry.getValue().getPort();
            if (valor.equals(ipPuerto)) {
                return entry.getKey();
            }
        }
        return null;
    }
}
