/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package entrega3;

import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;

/**
 *
 * @author Usuario
 */
public class Estructura {
    private static final Map<String, InetSocketAddress> listaUsuarios = new HashMap<>();

    public static synchronized void registrar(String nombre, InetSocketAddress direccion) {
        listaUsuarios.put(nombre, direccion);
    }

    public static synchronized void eliminar(String nombre) {
        listaUsuarios.remove(nombre);
    }

    public static synchronized Map<String, InetSocketAddress> obtenerCopia() {
        return new HashMap<>(listaUsuarios);
    }

    public static synchronized String buscarUsuarioPorDireccion(InetSocketAddress direccion) {
        for (Map.Entry<String, InetSocketAddress> entrada : listaUsuarios.entrySet()) {
            if (entrada.getValue().equals(direccion)) {
                return entrada.getKey();
            }
        }
        return null;
    }

    public static synchronized InetSocketAddress obtenerDireccion(String nombre) {
        return listaUsuarios.get(nombre);
    }
}
