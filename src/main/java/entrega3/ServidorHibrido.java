/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package entrega3;

import java.io.*;
import java.net.*;
import java.util.Map;

/**
 *
 * @author Usuario
 */
public class ServidorHibrido {
    private static final int PUERTO_UDP = 5000;
    private static final int PUERTO_TCP = 6000;
    private static final String DIRECTORIO = "repo";

    public static void main(String[] args) throws Exception {

        new File(DIRECTORIO).mkdirs();

        new Thread(ServidorHibrido::iniciarUDP).start();

        ServerSocket serverTCP = new ServerSocket(PUERTO_TCP);
        System.out.println("Servidor TCP activo...");

        while (true) {
            Socket cliente = serverTCP.accept();
            new Thread(() -> gestionarTCP(cliente)).start();
        }
    }

    // ================= UDP =================

    private static void iniciarUDP() {
        try {
            DatagramSocket socketUDP = new DatagramSocket(PUERTO_UDP);
            byte[] buffer = new byte[1024];

            while (true) {
                DatagramPacket paquete = new DatagramPacket(buffer, buffer.length);
                socketUDP.receive(paquete);

                String mensaje = new String(paquete.getData(), 0, paquete.getLength());
                InetSocketAddress origen = new InetSocketAddress(paquete.getAddress(), paquete.getPort());

                manejarUDP(mensaje, origen, socketUDP);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void manejarUDP(String mensaje, InetSocketAddress origen, DatagramSocket socketUDP) throws IOException {

        // LOGIN
        if (mensaje.startsWith("@hola#")) {
            String nombre = mensaje.split("#")[1];
            Estructura.registrar(nombre, origen);
            difundirUDP(nombre + " se ha conectado", null, socketUDP);
            return;
        }

        // SALIR
        if (mensaje.equalsIgnoreCase("SALIR")) {
            String nombre = Estructura.buscarUsuarioPorDireccion(origen);
            if (nombre != null) {
                Estructura.eliminar(nombre);
                difundirUDP(nombre + " se ha desconectado", null, socketUDP);
            }
            return;
        }

        // @quien
        if (mensaje.equalsIgnoreCase("@quien")) {
            StringBuilder sb = new StringBuilder("Usuarios conectados: ");
            for (String u : Estructura.obtenerCopia().keySet()) {
                sb.append(u).append(" ");
            }
            enviarUDP(sb.toString(), origen, socketUDP);
            return;
        }

        // MENSAJE PRIVADO
        if (mensaje.startsWith("@msg#")) {
            String[] partes = mensaje.split("#", 3);
            String destino = partes[1];
            String texto = partes[2];

            InetSocketAddress destinoDir = Estructura.obtenerDireccion(destino);
            String origenNombre = Estructura.buscarUsuarioPorDireccion(origen);

            if (destinoDir != null) {
                enviarUDP("Privado de " + origenNombre + ": " + texto, destinoDir, socketUDP);
            } else {
                enviarUDP("Usuario no encontrado", origen, socketUDP);
            }
            return;
        }

        // MENSAJE NORMAL
        String nombre = Estructura.buscarUsuarioPorDireccion(origen);
        if (nombre != null) {
            difundirUDP(nombre + ": " + mensaje, nombre, socketUDP);
        }
    }

    // ================= TCP =================

    private static void gestionarTCP(Socket cliente) {
        try {
            DataInputStream dis = new DataInputStream(cliente.getInputStream());
            DataOutputStream dos = new DataOutputStream(cliente.getOutputStream());

            String comando = dis.readUTF();

            if (comando.startsWith("SUBIR")) {
                procesarSubida(comando, dis, dos);
            } else if (comando.startsWith("BORRAR")) {
                procesarBorrado(comando, dos);
            }

            cliente.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void procesarSubida(String comando, DataInputStream dis, DataOutputStream dos) throws IOException {

        String nombreArchivo = comando.split(" ")[1];
        File destino = new File(DIRECTORIO + "/" + nombreArchivo);

        dos.writeUTF("OK");

        int tam = dis.readInt();
        byte[] buffer = new byte[tam];
        dis.readFully(buffer);

        FileOutputStream fos = new FileOutputStream(destino);
        fos.write(buffer);
        fos.close();

        dos.writeUTF("OK Recibido");

        System.out.println("Fichero recibido: " + nombreArchivo);

        // NOTIFICACIÓN UDP
        DatagramSocket socket = new DatagramSocket();
        difundirUDP("Nuevo fichero subido: " + nombreArchivo, null, socket);
        socket.close();
    }

    private static void procesarBorrado(String comando, DataOutputStream dos) throws IOException {
        String nombreArchivo = comando.split(" ")[1];
        File f = new File(DIRECTORIO + "/" + nombreArchivo);

        if (f.exists()) {
            f.delete();
            dos.writeUTF("OK Borrado");
        } else {
            dos.writeUTF("ERR No existe");
        }
    }

    // ================= UTIL =================

    public static void enviarUDP(String msg, InetSocketAddress dir, DatagramSocket socket) throws IOException {
        byte[] data = msg.getBytes();
        DatagramPacket paquete = new DatagramPacket(data, data.length, dir.getAddress(), dir.getPort());
        socket.send(paquete);
    }

    public static void difundirUDP(String msg, String excluir, DatagramSocket socket) throws IOException {
        Map<String, InetSocketAddress> copia = Estructura.obtenerCopia();
        for (Map.Entry<String, InetSocketAddress> e : copia.entrySet()) {
            if (excluir == null || !e.getKey().equals(excluir)) {
                enviarUDP(msg, e.getValue(), socket);
            }
        }
    }
}
