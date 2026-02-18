package entrega3;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * Servidor híbrido UDP + TCP (PSP).
 *
 * UDP: login/chat/notificaciones.
 * TCP: operaciones de fichero.
 */
public class ServidorHibrido {

    private static final int PUERTO_UDP = 5000;
    private static final int PUERTO_TCP = 6000;
    private static final String DIRECTORIO_REPO = "repo";
    private static final int MAX_SUBIDA_BYTES = 5 * 1024 * 1024; // 5MB

    // Directorio actual para comandos cd/md/listar/etc.
    private static File directorioActual = new File(DIRECTORIO_REPO);

    public static void main(String[] args) throws Exception {
        new File(DIRECTORIO_REPO).mkdirs();
        directorioActual.mkdirs();

        Thread hiloUDP = new Thread(ServidorHibrido::iniciarUDP, "udp-listener");
        hiloUDP.start();

        try (ServerSocket serverTCP = new ServerSocket(PUERTO_TCP)) {
            System.out.println("Servidor TCP activo en puerto " + PUERTO_TCP);
            System.out.println("Servidor UDP activo en puerto " + PUERTO_UDP);

            while (true) {
                Socket cliente = serverTCP.accept();
                new Thread(() -> gestionarTCP(cliente), "tcp-client-handler").start();
            }
        }
    }

    private static void iniciarUDP() {
        try (DatagramSocket socketUDP = new DatagramSocket(PUERTO_UDP)) {
            byte[] buffer = new byte[4096];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socketUDP.receive(packet);

                String mensaje = new String(packet.getData(), 0, packet.getLength()).trim();
                InetSocketAddress origen = new InetSocketAddress(packet.getAddress(), packet.getPort());

                procesarMensaje(mensaje, origen, socketUDP);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void procesarMensaje(String mensaje, InetSocketAddress origen, DatagramSocket socketUDP)
            throws IOException {

        // Mensaje ACK para broadcast fiable: no se procesa como chat.
        if (mensaje.startsWith("ACK#")) {
            return;
        }

        if (mensaje.startsWith("@hola#") || mensaje.startsWith("@login#")) {
            String[] partes = mensaje.split("#", 2);
            if (partes.length < 2 || partes[1].isBlank()) {
                enviarUDP("ERR: login inválido", origen, socketUDP);
                return;
            }

            String nombre = partes[1].trim();

            // Código anterior (sobrescribía nombre duplicado) - NO BORRADO:
            // Estructuras.addUsuario(nombre, origen);
            // broadcastUDP(nombre + " se ha conectado", null, socketUDP);

            if (Estructuras.existeUsuario(nombre)) {
                enviarUDP("ERR: usuario " + nombre + " ya existe", origen, socketUDP);
                return;
            }

            Estructuras.addUsuario(nombre, origen);
            broadcastUDPConAck("[SERVIDOR] " + nombre + " se ha conectado", null, socketUDP, true);
            return;
        }

        if (mensaje.equalsIgnoreCase("SALIR") || mensaje.equals(".")) {
            String nombre = Estructuras.buscarPorDireccion(origen);
            if (nombre != null) {
                Estructuras.removeUsuario(nombre);
                broadcastUDPConAck("[SERVIDOR] " + nombre + " se ha desconectado", null, socketUDP, true);
            }
            return;
        }

        if (mensaje.equalsIgnoreCase("!ALERTA")) {
            String nombre = Estructuras.buscarPorDireccion(origen);
            if (nombre == null) {
                enviarUDP("ERR: primero login con @hola#nombre", origen, socketUDP);
                return;
            }
            // Debe incluir al emisor.
            broadcastUDPConAck("[SERVIDOR] ¡ALARMA ACTIVADA POR " + nombre + "!", null, socketUDP, false);
            return;
        }

        if (mensaje.equalsIgnoreCase("@quien")) {
            StringJoiner joiner = new StringJoiner(", ", "Usuarios conectados: ", "");
            for (String user : Estructuras.getUsuariosCopia().keySet()) {
                joiner.add(user);
            }
            enviarUDP(joiner.toString(), origen, socketUDP);
            return;
        }

        if (mensaje.startsWith("@whois#")) {
            String[] partes = mensaje.split("#", 2);
            if (partes.length < 2 || partes[1].isBlank()) {
                enviarUDP("ERR: formato @whois#ip:puerto", origen, socketUDP);
                return;
            }
            String usuario = Estructuras.buscarPorIpPuerto(partes[1].trim());
            if (usuario == null) {
                enviarUDP("NO", origen, socketUDP);
            } else {
                enviarUDP("USUARIO " + usuario, origen, socketUDP);
            }
            return;
        }

        if (mensaje.startsWith("@msg#")) {
            String[] partes = mensaje.split("#", 3);
            if (partes.length < 3) {
                enviarUDP("ERR: formato privado => @msg#usuario#texto", origen, socketUDP);
                return;
            }

            String destino = partes[1].trim();
            String texto = partes[2].trim();
            String emisor = Estructuras.buscarPorDireccion(origen);
            InetSocketAddress direccionDestino = Estructuras.getDireccionUsuario(destino);

            if (direccionDestino == null) {
                enviarUDP("ERR: usuario destino no conectado", origen, socketUDP);
            } else {
                enviarUDP("Privado de " + emisor + ": " + texto, direccionDestino, socketUDP);
            }
            return;
        }

        String emisor = Estructuras.buscarPorDireccion(origen);
        if (emisor == null) {
            enviarUDP("ERR: primero debes hacer login con @hola#nombre", origen, socketUDP);
            return;
        }

        // Código anterior (broadcast sin acuse) - NO BORRADO:
        // broadcastUDP(emisor + ": " + mensaje, emisor, socketUDP);
        broadcastUDPConAck(emisor + ": " + mensaje, emisor, socketUDP, true);
    }

    private static void gestionarTCP(Socket cliente) {
        try (Socket socket = cliente;
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream())) {

            String comando = dis.readUTF().trim();

            if (comando.startsWith("SUBIR ")) {
                cmdSubir(comando, dis, dos);
            } else if (comando.startsWith("BAJAR ")) {
                cmdBajar(comando, dos);
            } else if (comando.equals("LISTAR")) {
                cmdListar(dos);
            } else if (comando.startsWith("BORRAR ")) {
                cmdBorrar(comando, dos);
            } else if (comando.startsWith("EXISTE ")) {
                cmdExiste(comando, dos);
            } else if (comando.startsWith("RENOMBRAR ")) {
                cmdRenombrar(comando, dos);
            } else if (comando.startsWith("cd ")) {
                cmdCd(comando, dos);
            } else if (comando.startsWith("md ")) {
                cmdMd(comando, dos);
            } else if (comando.startsWith("MGET ")) {
                cmdMget(comando, dos);
            } else if (comando.startsWith("KICK ")) {
                cmdKick(comando, dos);
            } else {
                dos.writeUTF("ERR: comando TCP no soportado");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static synchronized File archivoEnDirectorioActual(String nombre) {
        return new File(directorioActual, nombre);
    }

    private static void cmdSubir(String comando, DataInputStream dis, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: falta nombre de fichero");
            return;
        }

        String nombreArchivo = partes[1].trim();
        File destino = archivoEnDirectorioActual(nombreArchivo);

        dos.writeUTF("OK");

        int tam = dis.readInt();
        if (tam < 0) {
            dos.writeUTF("ERR: tamaño inválido");
            return;
        }

        if (tam > MAX_SUBIDA_BYTES) {
            dos.writeUTF("ERR TOO_BIG");
            return;
        }

        byte[] contenido = new byte[tam];

        // Código anterior de recepción - NO BORRADO:
        // dis.readFully(contenido);
        // try (FileOutputStream fos = new FileOutputStream(destino)) { fos.write(contenido); }

        dis.readFully(contenido);
        try (FileOutputStream fos = new FileOutputStream(destino)) {
            fos.write(contenido);
        }

        dos.writeUTF("OK Recibido");
        System.out.println("Fichero subido: " + nombreArchivo + " (" + tam + " bytes)");

        try (DatagramSocket avisoSocket = new DatagramSocket()) {
            broadcastUDPConAck("[SERVIDOR] Nuevo fichero subido: " + nombreArchivo, null, avisoSocket, false);
        }
    }

    private static void cmdBajar(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: falta nombre de fichero");
            return;
        }

        File fichero = archivoEnDirectorioActual(partes[1].trim());
        if (!fichero.exists() || !fichero.isFile()) {
            dos.writeUTF("ERR: no existe");
            return;
        }

        byte[] contenido = Files.readAllBytes(fichero.toPath());
        dos.writeUTF("OK " + contenido.length);
        dos.writeInt(contenido.length);
        dos.write(contenido);
    }

    private static synchronized void cmdListar(DataOutputStream dos) throws IOException {
        String[] archivos = directorioActual.list((dir, name) -> new File(dir, name).isFile());

        if (archivos == null || archivos.length == 0) {
            dos.writeUTF("OK Repositorio vacío");
            return;
        }

        StringJoiner joiner = new StringJoiner(", ", "OK ", "");
        for (String nombre : archivos) {
            joiner.add(nombre);
        }
        dos.writeUTF(joiner.toString());
    }

    private static void cmdBorrar(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: falta nombre de fichero");
            return;
        }

        File f = archivoEnDirectorioActual(partes[1].trim());
        if (f.exists() && f.isFile()) {
            if (f.delete()) {
                dos.writeUTF("OK Borrado");
            } else {
                dos.writeUTF("ERR: no se pudo borrar");
            }
        } else {
            dos.writeUTF("ERR: no existe");
        }
    }

    private static void cmdExiste(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("NO");
            return;
        }

        File fichero = archivoEnDirectorioActual(partes[1].trim());
        if (fichero.exists() && fichero.isFile()) {
            dos.writeUTF("SI " + fichero.length() + " bytes");
        } else {
            dos.writeUTF("NO");
        }
    }

    private static void cmdRenombrar(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ");
        if (partes.length < 3) {
            dos.writeUTF("ERR: uso RENOMBRAR origen destino");
            return;
        }

        File origen = archivoEnDirectorioActual(partes[1]);
        File destino = archivoEnDirectorioActual(partes[2]);

        if (!origen.exists() || !origen.isFile()) {
            dos.writeUTF("ERR: no existe");
            return;
        }
        if (destino.exists()) {
            dos.writeUTF("ERR: destino ya existe");
            return;
        }

        if (origen.renameTo(destino)) {
            dos.writeUTF("OK Renombrado");
        } else {
            dos.writeUTF("ERR: no se pudo renombrar");
        }
    }

    private static synchronized void cmdCd(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: uso cd carpeta");
            return;
        }

        File base = new File(DIRECTORIO_REPO).getCanonicalFile();
        File nuevo = new File(directorioActual, partes[1].trim()).getCanonicalFile();

        // Evitar salir de repo con ..
        if (!nuevo.getPath().startsWith(base.getPath())) {
            dos.writeUTF("ERR: fuera de repo");
            return;
        }

        if (!nuevo.exists() || !nuevo.isDirectory()) {
            dos.writeUTF("ERR: carpeta no existe");
            return;
        }

        directorioActual = nuevo;
        dos.writeUTF("OK " + directorioActual.getPath());
    }

    private static synchronized void cmdMd(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: uso md carpeta");
            return;
        }

        File nueva = new File(directorioActual, partes[1].trim());
        if (nueva.exists()) {
            dos.writeUTF("ERR: ya existe");
            return;
        }

        if (nueva.mkdirs()) {
            dos.writeUTF("OK Directorio creado");
        } else {
            dos.writeUTF("ERR: no se pudo crear");
        }
    }

    private static void cmdMget(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ");
        if (partes.length < 2) {
            dos.writeInt(0);
            return;
        }

        List<String> nombres = new ArrayList<>();
        for (int i = 1; i < partes.length; i++) {
            if (!partes[i].isBlank()) {
                nombres.add(partes[i].trim());
            }
        }

        dos.writeInt(nombres.size());
        for (String nombre : nombres) {
            File fichero = archivoEnDirectorioActual(nombre);
            dos.writeUTF(nombre);
            if (fichero.exists() && fichero.isFile()) {
                byte[] contenido = Files.readAllBytes(fichero.toPath());
                dos.writeBoolean(true);
                dos.writeInt(contenido.length);
                dos.write(contenido);
            } else {
                dos.writeBoolean(false);
            }
        }
    }

    private static void cmdKick(String comando, DataOutputStream dos) throws IOException {
        String[] partes = comando.split(" ", 2);
        if (partes.length < 2 || partes[1].isBlank()) {
            dos.writeUTF("ERR: uso KICK usuario");
            return;
        }

        String objetivo = partes[1].trim();
        InetSocketAddress dir = Estructuras.getDireccionUsuario(objetivo);
        if (dir == null) {
            dos.writeUTF("ERR: usuario no encontrado");
            return;
        }

        Estructuras.removeUsuario(objetivo);

        try (DatagramSocket udp = new DatagramSocket()) {
            enviarUDP("Has sido expulsado", dir, udp);
            broadcastUDPConAck("[SERVIDOR] " + objetivo + " ha sido expulsado", null, udp, false);
        }

        dos.writeUTF("OK KICK " + objetivo);
    }

    public static void enviarUDP(String msg, InetSocketAddress dir, DatagramSocket socket) throws IOException {
        byte[] data = msg.getBytes();
        DatagramPacket packet = new DatagramPacket(data, data.length, dir.getAddress(), dir.getPort());
        socket.send(packet);
    }

    public static void broadcastUDP(String msg, String excluir, DatagramSocket socket) throws IOException {
        Map<String, InetSocketAddress> copia = Estructuras.getUsuariosCopia();
        for (Map.Entry<String, InetSocketAddress> entry : copia.entrySet()) {
            if (excluir == null || !entry.getKey().equals(excluir)) {
                enviarUDP(msg, entry.getValue(), socket);
            }
        }
    }

    /**
     * Broadcast con acuse (ACK) de clientes.
     *
     * El mensaje viaja con etiqueta [BCAST-ID:xxx]. Los clientes, al recibirlo,
     * responden por UDP "ACK#xxx". El servidor espera un pequeño timeout y
     * muestra cuántos confirmaron.
     */
    public static void broadcastUDPConAck(String msg, String excluir, DatagramSocket socket, boolean excluirEmisor)
            throws IOException {
        Map<String, InetSocketAddress> copia = Estructuras.getUsuariosCopia();
        String id = UUID.randomUUID().toString();

        List<InetSocketAddress> destinos = new ArrayList<>();
        for (Map.Entry<String, InetSocketAddress> entry : copia.entrySet()) {
            if (excluir == null || !entry.getKey().equals(excluir) || !excluirEmisor) {
                destinos.add(entry.getValue());
            }
        }

        for (InetSocketAddress dir : destinos) {
            enviarUDP("[BCAST-ID:" + id + "] " + msg, dir, socket);
        }

        int entregados = 0;
        int objetivo = destinos.size();
        int timeoutOriginal = socket.getSoTimeout();

        try {
            socket.setSoTimeout(300);
            long fin = System.currentTimeMillis() + 300;

            while (System.currentTimeMillis() < fin && entregados < objetivo) {
                try {
                    byte[] ackBuffer = new byte[512];
                    DatagramPacket ackPacket = new DatagramPacket(ackBuffer, ackBuffer.length);
                    socket.receive(ackPacket);
                    String ack = new String(ackPacket.getData(), 0, ackPacket.getLength()).trim();
                    if (ack.equals("ACK#" + id)) {
                        entregados++;
                    }
                } catch (SocketTimeoutException ignored) {
                    break;
                }
            }
        } finally {
            socket.setSoTimeout(timeoutOriginal);
        }

        System.out.println("Mensaje entregado a " + entregados + "/" + objetivo + " usuarios");
    }
}
