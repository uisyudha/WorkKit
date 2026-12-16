# Katalog Web Service BPJS Kesehatan — Trust Mark

> Rangkuman lengkap seluruh katalog Web Service pada aplikasi **BPJS Kesehatan Trust Mark** (`dvlp.bpjs-kesehatan.go.id:8888/trust-mark`), mencakup **50 halaman katalog** dari 8 kelompok layanan.  
>   
> Dirangkum: 19 Agustus 2026 · Lingkungan: **Development**

---

## Daftar Isi

| § | Kelompok | Halaman katalog |
| :---- | :---- | :---- |
| 1 | **Base URL** | Base URL Web Service Development |
| 2 | **Aplicares** | Ketersediaan Kamar |
| 3 | **VClaim (FKRTL)** | Panduan · Create Signature · Decrypt · Peserta · Monitoring · LPK · PRB · Referensi · Rencana Kontrol · Rujukan · SEP |
| 4 | **Antrean RS** | WS BPJS · WS RS |
| 5 | **Apotek** | Referensi · Obat · Pelayanan Obat · Resep · SEP · Monitoring · PRB |
| 6 | **PCare (FKTP)** | Create Signature · Decrypt · Pendaftaran · Kunjungan · Peserta · Obat · Tindakan · MCU · Diagnosa · Dokter · Kelompok · Kesadaran · Poli · Provider · Spesialis · Status Pulang · Alergi · Prognosa · Skrining |
| 7 | **Antrean FKTP** | WS FKTP · WS BPJS |
| 8 | **i-Care JKN / WS Rekam Medis** | i-Care · Insert Rekam Medis · Medical Record Format · Create Signature FKRTL · Create Signature FKTP · Decrypt · Help |

### Catatan umum

- **Autentikasi.** Sebagian besar WS BPJS memakai header `X-cons-id`, `X-timestamp`, `X-signature` (HMAC-SHA256), dan `user_key`. PCare & i-Care FKTP menambahkan `X-authorization` (Base64). WS Antrean yang dibuat RS/FKTP memakai `x-token` \+ `x-username`.  
- **Enkripsi response.** Response VClaim, PCare, i-Care, dan sebagian Antrean dikembalikan dalam bentuk **terkompresi (Lz-string) \+ terenkripsi (AES-256 CBC / SHA-256)** — lihat §3.2.  
- **Metadata code.** Umumnya `200` \= Sukses, `201` \= Gagal/Created (tergantung service). Pada WS Antrean, `202` \= Pasien Baru.  
- Placeholder `{Base URL}` dan `{Service Name}` mengikuti tabel Base URL di §1.

---

## 1\. Base URL Web Service (Development)

| Layanan | Base URL |
| :---- | :---- |
| VClaim | `https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev` |
| Antrean RS | `https://apijkn-dev.bpjs-kesehatan.go.id/antreanrs_dev` |
| Antrean FKTP | `https://apijkn-dev.bpjs-kesehatan.go.id/antreanfktp_dev` |
| Apotek | `https://apijkn-dev.bpjs-kesehatan.go.id/apotek-rest-dev` |
| PCare | `https://apijkn-dev.bpjs-kesehatan.go.id/pcare-rest-dev` |
| iCare JKN | `https://apijkn-dev.bpjs-kesehatan.go.id/ihs_dev` |
| eRekamMedis | `https://apijkn-dev.bpjs-kesehatan.go.id/erekammedis_dev` |

## 2\. Aplicares — Ketersediaan Kamar

Format: JSON.

### 2.1. Referensi Kamar

- **URL:** `{Base URL}/aplicaresws/rest/ref/kelas`  
- **Fungsi:** Referensi Kamar  
- **Method:** `GET`  
- **Header:** `Content-Type: application/json`

**Response**

{

  "metadata": { "code": 1, "message": "OK", "totalitems": 16 },

  "response": {

    "list": \[

      { "kodekelas": "NON", "namakelas": "-" },

      { "kodekelas": "VVP", "namakelas": "VVIP" }

    \]

  }

}

### 2.2. Update Ketersediaan Tempat Tidur

- **URL:** `{Base URL}/aplicaresws/rest/bed/update/{kodeppk}`  
- **Fungsi:** Update Ketersediaan Tempat Tidur  
- **Method:** `POST`  
- **Header:** `Content-Type: application/json`

**Parameter**

| Parameter | Keterangan |
| :---- | :---- |
| `kodekelas` | Kode kelas ruang rawat sesuai dengan mapping BPJS Kesehatan |
| `koderuang` | Kode ruangan Rumah Sakit |
| `namaruang` | Nama ruang rawat Rumah Sakit |
| `kapasitas` | Kapasitas ruang Rumah Sakit |
| `tersedia` | Jumlah tempat tidur yang kosong / dapat ditempati pasien baru |
| `tersediapria` \* | Jumlah tempat tidur kosong untuk pasien baru laki-laki |
| `tersediawanita` \* | Jumlah tempat tidur kosong untuk pasien baru perempuan |
| `tersediapriawanita` \* | Jumlah tempat tidur kosong untuk pasien baru laki-laki atau perempuan |

\* Untuk Rumah Sakit yang ingin mencantumkan informasi ketersediaan tempat tidur terpisah untuk pasien laki-laki, perempuan, atau laki-laki/perempuan.

**Request**

{

  "kodekelas": "VIP",

  "koderuang": "RG01",

  "namaruang": "Ruang Anggrek VIP",

  "kapasitas": "20",

  "tersedia": "10",

  "tersediapria": "0",

  "tersediawanita": "0",

  "tersediapriawanita": "0"

}

### 2.3. Ruangan Baru

- **URL:** `{Base URL}/aplicaresws/rest/bed/create/{kodeppk}`  
- **Fungsi:** Insert Ruangan Baru  
- **Method:** `POST`  
- **Header:** `Content-Type: application/json`  
- **Parameter:** sama dengan Update Ketersediaan Tempat Tidur (lihat 2.2)

**Request**

{

  "kodekelas": "VIP",

  "koderuang": "RG01",

  "namaruang": "Ruang Anggrek VIP",

  "kapasitas": "20",

  "tersedia": "10",

  "tersediapria": "0",

  "tersediawanita": "0",

  "tersediapriawanita": "0"

}

### 2.4. Ketersediaan Kamar RS

- **URL:** `{Base URL}/aplicaresws/rest/bed/read/{kodeppk}/{start}/{limit}`  
- **Fungsi:** Melihat Data Ketersediaan Kamar RS  
- **Method:** `GET`  
- **Header:** `Accept: application/json`  
- **Parameter:** nama atau kode faskes

**Catatan:** `start` dan `limit` berfungsi untuk paging. Jika Rumah Sakit ingin menampilkan data dari baris pertama sampai baris kesepuluh maka `start = 1` dan `limit = 1`; nilai `start` dimulai dari 1\.

### 2.5. Hapus Ruangan

- **URL:** `{Base URL}/aplicaresws/rest/bed/delete/{kodeppk}`  
- **Fungsi:** Hapus Ruangan  
- **Method:** `POST`  
- **Header:** `Content-Type: application/json`

**Parameter**

| Parameter | Keterangan |
| :---- | :---- |
| `kodekelas` | Kode kelas ruang rawat sesuai dengan mapping BPJS Kesehatan |
| `koderuang` | Kode ruangan Rumah Sakit |

**Request**

{ "kodekelas": "VIP", "koderuang": "RG01" }

## 3\. VClaim (FKRTL)

### 3.0. Panduan

- **DOKUMEN:** *Download Panduan Bridging VClaim Versi 2* (tautan unduhan tersedia pada halaman Panduan di aplikasi Trust Mark).

### 3.1. Create Signature (Autentikasi Umum)

#### Overview

Secara umum, hampir setiap pemanggilan web service harus mencantumkan beberapa variabel pada HTTP Header untuk menambahkan informasi maupun untuk proses validasi:

| \# | Nama Header | Nilai (contoh) | Keterangan |
| :---- | :---- | :---- | :---- |
| 1 | `X-cons-id` | `743627386` | Consumer ID dari BPJS Kesehatan |
| 2 | `X-timestamp` | `234234234` | Generated unix-based timestamp |
| 3 | `X-signature` | `DogC5UiQurNcigrBdQ3QN5oYvXeUF5E82I/LHUcI9v0=` | Generated signature dengan pola HMAC-256 |
| 4 | `user_key` | `d795b04f4a72d74fae727be9da0xxxxx` | user\_key untuk akses webservice |

1. **X-cons-id** — kode consumer (pengakses web service). Kode ini diberikan oleh BPJS Kesehatan.  
2. **X-timestamp** — waktu yang di-generate oleh client saat memanggil setiap service. Ditulis dalam format *unix-based time* (angka, bukan format tanggal). Menggunakan Coordinated Universal Time (UTC), dengan rumus: `(local time in UTC timezone in seconds) - (1970-01-01 in seconds)`.  
3. **X-signature** — hasil pembuatan signature oleh client, menggunakan pola **HMAC-SHA256**.  
4. **user\_key** — key untuk mengakses web service. Setiap service consumer memiliki user\_key masing-masing.

Untuk dapat mengakses web service BPJS Kesehatan (*service provider*), pemanggil web service (*service consumer*) akan mendapatkan:

- Consumer ID  
- Consumer Secret

Informasi **Consumer Secret hanya disimpan oleh service consumer** dan tidak dikirim ke server web service, demi pengamanan yang lebih baik. Consumer Secret dibutuhkan untuk men-generate Signature (`X-signature`).

**Contoh:**

consumerID     : 1234

consumerSecret : pwd

timestamp      : 433223232

variabel1      : consumerID\&timestamp

variabel1      : 1234&433223232

#### Signature

Metode signature yang digunakan adalah **HMAC-SHA256**, di mana saat generate signature dibutuhkan parameter *message* dan *key*.

Contoh hasil generate HMAC-SHA256 (hasil generate dari server BPJS Kesehatan):

message : aaa

key     : bbb

hasil   : 20BKS3PWnD3XU4JbSSZvVlGi2WWnDa8Sv9uHJ+wsELA=

Formula:

Signature : HMAC-256(value : key)

value     : variabel1

key       : consumerSecret

Signature : HMAC-256(variabel1 : consumerSecret)

#### Contoh Pembuatan Signature

Tersedia contoh untuk: **Java, PHP, C\#, VB.Net, Ruby, Python, Cocoa (iOS & Mac)**.

Java import java.io.ByteArrayOutputStream;

import java.io.IOException;

import java.io.UnsupportedEncodingException;

import java.net.URLEncoder;

import java.security.GeneralSecurityException;

import javax.crypto.Mac;

import javax.crypto.spec.SecretKeySpec;

import org.springframework.security.crypto.codec.Base64;

public class BpjsApi {

    public static void main(String\[\] args) throws GeneralSecurityException, IOException {

        String secretKey \= "secretKey";

        String salt \= "0123456789";

        String generateHmacSHA256Signature \= generateHmacSHA256Signature(salt, secretKey);

        System.out.println("Signature: " \+ generateHmacSHA256Signature);

        String urlEncodedSign \= URLEncoder.encode(generateHmacSHA256Signature, "UTF-8");

        System.out.println("Url encoded value: " \+ urlEncodedSign);

    }

    public static String generateHmacSHA256Signature(String data, String key) throws GeneralSecurityException {

        byte\[\] hmacData \= null;

        try {

            SecretKeySpec secretKey \= new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256");

            Mac mac \= Mac.getInstance("HmacSHA256");

            mac.init(secretKey);

            hmacData \= mac.doFinal(data.getBytes("UTF-8"));

            return new Base64Encoder().encode(hmacData);

        } catch (UnsupportedEncodingException e) {

            throw new GeneralSecurityException(e);

        }

    }

}

PHP \<?php

$data \= "testtesttest";

$secretKey \= "secretkey";

// Computes the timestamp

date\_default\_timezone\_set('UTC');

$tStamp \= strval(time()-strtotime('1970-01-01 00:00:00'));

// Computes the signature by hashing the salt with the secret key as the key

$signature \= hash\_hmac('sha256', $data."&".$tStamp, $secretKey, true);

// base64 encode

$encodedSignature \= base64\_encode($signature);

// urlencode

// $encodedSignature \= urlencode($encodedSignature);

echo "X-cons-id: " .$data ." ";

echo "X-timestamp:" .$tStamp ." ";

echo "X-signature: " .$encodedSignature;

?\>

C\# namespace BpjsIntegration

{

    class Program

    {

        static void Main()

        {

            var data \= "testtesttest";

            var secretKey \= "secretkey";

            // Initialize the keyed hash object using the secret key as the key

            HMACSHA256 hashObject \= new HMACSHA256(Encoding.UTF8.GetBytes(secretKey));

            // Computes the signature by hashing the salt with the secret key as the key

            var signature \= hashObject.ComputeHash(Encoding.UTF8.GetBytes(data));

            // Base 64 Encode

            var encodedSignature \= Convert.ToBase64String(signature);

            // URLEncode

            // encodedSignature \= System.Web.HttpUtility.UrlEncode(encodedSignature);

            Console.WriteLine("Voila\! A signature: " \+ encodedSignature);

            Console.ReadKey();

        }

    }

}

VB.Net Imports System.Security.Cryptography

Imports System.Text

Namespace BpjsIntegration

    Class Program

        Private Shared Sub Main()

            Dim data \= "testtesttest"

            Dim secretKey \= "secretkey"

            ' Initialize the keyed hash object using the secret key as the key

            Dim hashObject As New HMACSHA256(Encoding.UTF8.GetBytes(secretKey))

            ' Computes the signature by hashing the salt with the secret key as the key

            Dim signature \= hashObject.ComputeHash(Encoding.UTF8.GetBytes(data))

            ' Base 64 Encode

            Dim encodedSignature \= Convert.ToBase64String(signature)

            ' URLEncode

            ' encodedSignature \= System.Web.HttpUtility.UrlEncode(encodedSignature)

            Console.WriteLine("Voila\! A signature: " & encodedSignature)

            Console.ReadKey()

        End Sub

    End Class

End Namespace

Ruby \# Required Libraries

require 'openssl'

require 'base64'

require 'URI'

data \= "testtesttest"

secret\_key \= "secretkey"

\# URL encode

def urlncode(string)

  URI.escape(string, Regexp.new("\[Generating an API Signature^\#{URI::PATTERN::UNRESERVED}\]"))

end

\# Computes the signature by hashing the salt with the secret key as the key

hash \= OpenSSL::HMAC.digest('sha256', secret\_key, data)

\# base64 encode...

\# signature \= urlncode(Base64.encode64(hash));

Python import hashlib

import random

import base64

import urllib

import hmac

data \= "testtesttest"

secretkey \= "secretkey"

\# Computes the signature by hashing the data with the secret key as the key

signature \= hmac.new(secretkey, msg=data, digestmod=hashlib.sha256).digest()

\# base64 encode...

encodedSignature \= base64.encodestring(signature).replace('\\n', '')

\# urlencode...

\# encodedSignature \= urllib.quote(encodedSignature)

print "Voila\! A signature: " \+ encodedSignature

Cocoa (iOS & Mac) \-(NSUInteger)GenerateSalt

{

    // random number (change the modulus to the length you'd like)

    NSUInteger r \= arc4random() % 100000;

    return r;

}

\-(NSString \*)GenerateSignatureUsingSalt:(NSUInteger)salt

{

    NSString \*key \= SECRET\_KEY;  // define your Secret Key string

    NSString \*data \= \[NSString stringWithFormat:"%u", salt\]; // convert your random number

    const char \*cKey \= \[key cStringUsingEncoding:NSUTF8StringEncoding\];

    const char \*cData \= \[data cStringUsingEncoding:NSUTF8StringEncoding\];

    unsigned char cHMAC\[CC\_SHA256\_DIGEST\_LENGTH\];

    // Hash the salt with the secret key

    CCHmac(kCCHmacAlgSHA256, cKey, strlen(cKey), cData, strlen(cData), cHMAC);

    // Create a data structure

    NSData \*HMAC \= \[\[NSData alloc\] initWithBytes:cHMAC length:sizeof(cHMAC)\];

    // Base64-encode the signature

    NSString \*hash \= \[HMAC base64Encoding\];

    return signatureURL;

}

#### \#\#\# 3.2. How to Decrypt Overview

Response kembalian dari web service VClaim sudah dalam bentuk **terkompresi dan terenkripsi**.

- Kompresi service menggunakan metode: **Lz-string**  
- Enkripsi menggunakan metode: **AES 256 (mode CBC) – SHA256**  
- Key enkripsi: `consid + conspwd + timestamp request` (concatenate string)

Langkah proses melakukan decrypt data response:

1. **Dekripsi** : AES 256 (mode CBC) – SHA256  
2. **Dekompresi** : Lz-string (`decompressFromEncodedURIComponent`)

key : consid \+ conspwd \+ timestamp request (concatenate string)

#### Contoh Penggunaan Decrypt Service

Tersedia contoh untuk: **Java, PHP, C\#, Python** (tab Cocoa juga tersedia, isinya sama dengan contoh signature Cocoa).

Java import java.nio.charset.StandardCharsets;

import java.security.InvalidAlgorithmParameterException;

import java.security.InvalidKeyException;

import java.security.MessageDigest;

import java.security.NoSuchAlgorithmException;

import java.util.Base64;

import javax.crypto.BadPaddingException;

import javax.crypto.Cipher;

import javax.crypto.IllegalBlockSizeException;

import javax.crypto.NoSuchPaddingException;

import javax.crypto.SecretKey;

import javax.crypto.spec.IvParameterSpec;

import javax.crypto.spec.SecretKeySpec;

import id.go.bpjskesehatan.arsws.entitas.AesKeySpec;

public class Enc {

    public static final String ALGORITHM \= "AES/CBC/PKCS5Padding";

    public static AesKeySpec generateKey(String key)

            throws NoSuchPaddingException, NoSuchAlgorithmException,

            InvalidAlgorithmParameterException, InvalidKeyException,

            BadPaddingException, IllegalBlockSizeException {

        MessageDigest digest \= MessageDigest.getInstance("SHA-256");

        byte\[\] \_hashKey \= digest.digest(key.getBytes(StandardCharsets.UTF\_8));

        byte\[\] \_hashIv \= new byte\[16\];

        for (int i \= 0; i \< 16; i++) {

            \_hashIv\[i\] \= \_hashKey\[i\];

        }

        AesKeySpec aesKeySpec \= new AesKeySpec();

        SecretKeySpec \_key \= new SecretKeySpec(\_hashKey, "AES");

        IvParameterSpec \_iv \= new IvParameterSpec(\_hashIv);

        aesKeySpec.setKey(\_key);

        aesKeySpec.setIv(\_iv);

        return aesKeySpec;

    }

    public static String decrypt(String cipherText, SecretKeySpec key, IvParameterSpec iv)

            throws NoSuchPaddingException, NoSuchAlgorithmException,

            InvalidAlgorithmParameterException, InvalidKeyException,

            BadPaddingException, IllegalBlockSizeException {

        Cipher cipher \= Cipher.getInstance(ALGORITHM);

        cipher.init(Cipher.DECRYPT\_MODE, key, iv);

        byte\[\] plainText \= cipher.doFinal(Base64.getDecoder().decode(cipherText));

        return new String(plainText);

    }

    String respon \= LZString.decompressFromEncodedURIComponent(lzString);

}

PHP \<?php

require\_once 'vendor/autoload.php';

// function decrypt

function stringDecrypt($key, $string){

    $encrypt\_method \= 'AES-256-CBC';

    // hash

    $key\_hash \= hex2bin(hash('sha256', $key));

    // iv \- encrypt method AES-256-CBC expects 16 bytes \- else you will get a warning

    $iv \= substr(hex2bin(hash('sha256', $key)), 0, 16);

    $output \= openssl\_decrypt(base64\_decode($string), $encrypt\_method, $key\_hash, OPENSSL\_RAW\_DATA, $iv);

    return $output;

}

// function lzstring decompress

// download libraries lzstring : https://github.com/nullpunkt/lz-string-php

function decompress($string){

    return \\LZCompressor\\LZString::decompressFromEncodedURIComponent($string);

}

?\>

C\# namespace BpjsIntegration

{

    class Program

    {

        public string Decrypt(string key, string data)

        {

            string decData \= null;

            byte\[\]\[\] keys \= GetHashKeys(key);

            try

            {

                decData \= DecryptStringFromBytes\_Aes(data, keys\[0\], keys\[1\]);

            }

            catch (CryptographicException) { }

            catch (ArgumentNullException) { }

            return decData;

        }

        private static string DecryptStringFromBytes\_Aes(string cipherTextString, byte\[\] Key, byte\[\] IV)

        {

            byte\[\] cipherText \= Convert.FromBase64String(cipherTextString);

            if (cipherText \== null || cipherText.Length \<= 0\)

                throw new ArgumentNullException("cipherText");

            if (Key \== null || Key.Length \<= 0\)

                throw new ArgumentNullException("Key");

            if (IV \== null || IV.Length \<= 0\)

                throw new ArgumentNullException("IV");

            string plaintext \= null;

            using (Aes aesAlg \= Aes.Create())

            {

                aesAlg.Key \= Key;

                aesAlg.IV \= IV;

                ICryptoTransform decryptor \= aesAlg.CreateDecryptor(aesAlg.Key, aesAlg.IV);

                using (MemoryStream msDecrypt \= new MemoryStream(cipherText))

                {

                    using (CryptoStream csDecrypt \= new CryptoStream(msDecrypt, decryptor, CryptoStreamMode.Read))

                    {

                        using (StreamReader srDecrypt \= new StreamReader(csDecrypt))

                        {

                            plaintext \= srDecrypt.ReadToEnd();

                        }

                    }

                }

            }

            return plaintext;

        }

        private byte\[\]\[\] GetHashKeys(string key)

        {

            byte\[\]\[\] result \= new byte\[2\]\[\];

            Encoding enc \= Encoding.UTF8;

            SHA256 sha2 \= new SHA256CryptoServiceProvider();

            byte\[\] rawKey \= enc.GetBytes(key);

            byte\[\] rawIV \= enc.GetBytes(key);

            byte\[\] hashKey \= sha2.ComputeHash(rawKey);

            byte\[\] hashIV \= sha2.ComputeHash(rawIV);

            Array.Resize(ref hashIV, 16);

            result\[0\] \= hashKey;

            result\[1\] \= hashIV;

            return result;

        }

        /// Decrypted

        string LZDecrypted \= \_security.Decrypt(key, textenc);

        string result \= LZString.decompressFromEncodedURIComponent(LZDecrypted);

    }

}

// source: https://msdn.microsoft.com/de-de/library/system.security.cryptography.aes(v=vs.110).aspx

Python import hashlib

from Crypto.Cipher import AES

from Crypto.Util.Padding import pad, unpad

import base64

import lzstring

def decrypt(key, txt\_enc):

    x \= lzstring.LZString()

    key\_hash \= hashlib.sha256(key.encode('utf-8')).digest()

    mode \= AES.MODE\_CBC

    \# decrypt

    decryptor \= AES.new(key\_hash\[0:32\], mode, IV=key\_hash\[0:16\])

    plain \= decryptor.decrypt(base64.b64decode(txt\_enc))

    decompress \= x.decompressFromEncodedURIComponent(plain.decode('utf-8'))

    return decompress

\#\#\# 3.3. Peserta Semua service: `Content-Type: application/json; charset=utf-8`, Format JSON.

#### 3.3.1. Pencarian Peserta by No. Kartu BPJS

- **URL:** `{BASE URL}/{Service Name}/Peserta/nokartu/{parameter 1}/tglSEP/{parameter 2}`  
- **Fungsi:** Pencarian data peserta BPJS Kesehatan  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kartu  
- **Parameter 2:** Tanggal Pelayanan/SEP — format `yyyy-MM-dd`

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "peserta": {

      "cob": { "nmAsuransi": null, "noAsuransi": null, "tglTAT": null, "tglTMT": null },

      "hakKelas": { "keterangan": "KELAS I", "kode": "1" },

      "informasi": { "dinsos": null, "noSKTM": null, "prolanisPRB": null },

      "jenisPeserta": { "keterangan": "PEGAWAI SWASTA", "kode": "13" },

      "mr": { "noMR": null, "noTelepon": null },

      "nama": "TRI M",

      "nik": "3319022010810007",

      "noKartu": "0011336526592",

      "pisa": "1",

      "provUmum": { "kdProvider": "0138U020", "nmProvider": "KPRJ PALA MEDIKA" },

      "sex": "L",

      "statusPeserta": { "keterangan": "AKTIF", "kode": "0" },

      "tglCetakKartu": "2016-02-12",

      "tglLahir": "1981-10-10",

      "tglTAT": "2014-12-31",

      "tglTMT": "2008-10-01",

      "umur": {

        "umurSaatPelayanan": "35 tahun ,1 bulan ,11 hari",

        "umurSekarang": "35 tahun ,2 bulan ,10 hari"

      }

    }

  }

}

#### 3.3.2. Pencarian Peserta by NIK

- **URL:** `{BASE URL}/{Service Name}/Peserta/nik/{parameter 1}/tglSEP/{parameter 2}`  
- **Fungsi:** Pencarian data peserta berdasarkan NIK Kependudukan  
- **Method:** `GET`  
- **Parameter 1:** NIK KTP  
- **Parameter 2:** Tanggal Pelayanan/SEP — format `yyyy-MM-dd`

**Response:** struktur sama persis dengan 3.3.1 (objek `response.peserta` lengkap dengan `cob`, `hakKelas`, `informasi`, `jenisPeserta`, `mr`, `nama`, `nik`, `noKartu`, `pisa`, `provUmum`, `sex`, `statusPeserta`, `tglCetakKartu`, `tglLahir`, `tglTAT`, `tglTMT`, `umur`).

### 3.4. Monitoring

Semua service: `Method GET`, Format JSON, `Content-Type: application/json; charset=utf-8`.

#### 3.4.1. Data Kunjungan

- **URL:** `{Base URL}/{Service Name}/Monitoring/Kunjungan/Tanggal/{Parameter 1}/JnsPelayanan/{Parameter 2}`  
- **Fungsi:** Data Kunjungan  
- **Parameter 1:** Tanggal SEP, format `yyyy-mm-dd`  
- **Parameter 2:** Jenis Pelayanan (1. Inap, 2\. Jalan)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "sep": \[

      {

        "diagnosa": "K65.0",

        "jnsPelayanan": "R.Inap",

        "kelasRawat": "2",

        "nama": "HANIF ABDURRAHMAN",

        "noKartu": "0001819122189",

        "noSep": "0301R00110170000004",

        "noRujukan": "0301U01108180200084",

        "poli": null,

        "tglPlgSep": "2017-10-03",

        "tglSep": "2017-10-01"

      },

      {

        "diagnosa": "I50.0",

        "jnsPelayanan": "R.Inap",

        "kelasRawat": "3",

        "nama": "ASRIZAL",

        "noKartu": "0002283324674",

        "noSep": "0301R00110170000005",

        "noRujukan": "0301U01108180200184",

        "poli": null,

        "tglPlgSep": "2017-10-10",

        "tglSep": "2017-10-01"

      }

    \]

  }

}

#### 3.4.2. Data Klaim

- **URL:** `{Base URL}/{Service Name}/Monitoring/Klaim/Tanggal/{Parameter 1}/JnsPelayanan/{Parameter 2}/Status/{Parameter 3}`  
- **Fungsi:** Data Klaim  
- **Parameter 1:** Tanggal Pulang, format `yyyy-mm-dd`  
- **Parameter 2:** Jenis Pelayanan (1. Inap, 2\. Jalan)  
- **Parameter 3:** Status Klaim (1. Proses Verifikasi, 2\. Pending Verifikasi, 3\. Klaim)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "klaim": \[

      {

        "Inacbg": { "kode": "N-3-15-0", "nama": "DIALYSIS" },

        "biaya": {

          "byPengajuan": "991200",

          "bySetujui": "0",

          "byTarifGruper": "991200",

          "byTarifRS": "1170689",

          "byTopup": "0"

        },

        "kelasRawat": "3",

        "noFPK": "",

        "noSEP": "0301R00109170001280",

        "peserta": { "nama": "NUR", "noKartu": "0033681422715", "noMR": "974956" },

        "poli": "Hemodialisa",

        "status": "Proses Verifikasi",

        "tglPulang": "2017-09-02",

        "tglSep": "2017-09-02"

      },

      {

        "Inacbg": { "kode": "N-3-15-0", "nama": "DIALYSIS" },

        "biaya": {

          "byPengajuan": "991200",

          "bySetujui": "0",

          "byTarifGruper": "991200",

          "byTarifRS": "1015000",

          "byTopup": "0"

        },

        "kelasRawat": "3",

        "noFPK": "",

        "noSEP": "0301R00109170000094",

        "peserta": { "nama": "YUH", "noKartu": "0223416974628", "noMR": "878410" },

        "poli": "Hemodialisa",

        "status": "Proses Verifikasi",

        "tglPulang": "2017-09-02",

        "tglSep": "2017-09-02"

      }

    \]

  }

}

#### 3.4.3. Data Histori Pelayanan Peserta

- **URL:** `{Base URL}/{Service Name}/monitoring/HistoriPelayanan/NoKartu/{Parameter 1}/tglMulai/{Parameter 2}/tglAkhir/{Parameter 3}`  
- **Fungsi:** Histori Pelayanan Per Peserta  
- **Parameter 1:** No. Kartu Peserta  
- **Parameter 2:** Tgl Mulai Pencarian (`yyyy-mm-dd`)  
- **Parameter 3:** Tgl Akhir Pencarian (`yyyy-mm-dd`)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "histori": \[

      {

        "diagnosa": "A00.1 \- Cholera due to Vibrio cholerae 01, biovar eltor",

        "jnsPelayanan": "1",

        "kelasRawat": "Kelas 1",

        "namaPeserta": "STAMI",

        "noKartu": "0001160271256",

        "noSep": "0301R0110818V200084",

        "noRujukan": "0301U01108180200084",

        "poli": "",

        "ppkPelayanan": "RS YOS SUDARSO",

        "tglPlgSep": "2018-07-11",

        "tglSep": "2018-07-09"

      },

      {

        "diagnosa": "A00.1 \- Cholera due to Vibrio cholerae 01, biovar eltor",

        "jnsPelayanan": "2",

        "kelasRawat": null,

        "namaPeserta": "STAMI",

        "noKartu": "0001160271256",

        "noSep": "0301R0110818V100085",

        "noRujukan": "0301U01108180201084",

        "poli": "",

        "ppkPelayanan": "RS YOS SUDARSO",

        "tglPlgSep": "2018-08-09",

        "tglSep": "2018-08-09"

      }

    \]

  }

}

#### 3.4.4. Data Klaim Jaminan Jasa Raharja

- **URL:** `{Base URL}/{Service Name}/monitoring/JasaRaharja/JnsPelayanan/{Parameter 1}/tglMulai/{Parameter 2}/tglAkhir/{Parameter 3}`  
- **Fungsi:** Monitoring Klaim Jasa Raharja  
- **Parameter 1:** Jenis Pelayanan (1. Rawat Inap, 2\. Rawat Jalan)  
- **Parameter 2:** Tgl Mulai Pencarian (`yyyy-mm-dd`)  
- **Parameter 3:** Tgl Akhir Pencarian (`yyyy-mm-dd`)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "jaminan": \[

      {

        "sep": {

          "noSEP": "0301R0110818V100085",

          "tglSEP": "2018-08-09",

          "tglPlgSEP": "2018-08-09",

          "noMr": "AA-01-11",

          "jnsPelayanan": "2",

          "poli": "INT",

          "diagnosa": "A00.1",

          "peserta": {

            "noKartu": "0001161271256",

            "nama": "JASA RAHARJA",

            "noMR": "AA-01-11"

          }

        },

        "jasaRaharja": {

          "tglKejadian": "2018-08-09",

          "noRegister": "AA-JR-0801",

          "ketStatusDijamin": "Dijamin",

          "ketStatusDikirim": "Sukses",

          "biayaDijamin": "100000",

          "plafon": "20000000",

          "jmlDibayar": "10000",

          "resultsJasaRaharja": "Sukses"

        }

      },

      {

        "sep": {

          "noSEP": "0301R0110818V100185",

          "tglSEP": "2018-08-09",

          "tglPlgSEP": "2018-08-09",

          "noMr": "AA-01-11",

          "jnsPelayanan": "2",

          "poli": "INT",

          "diagnosa": "A00.1",

          "peserta": {

            "noKartu": "0003361271256",

            "nama": "JASA RAHARJA",

            "noMR": "AA-01-11"

          }

        },

        "jasaRaharja": {

          "tglKejadian": "2018-08-09",

          "noRegister": "AA-JR-0801",

          "ketStatusDijamin": "Dijamin",

          "ketStatusDikirim": "Sukses",

          "biayaDijamin": "100000",

          "plafon": "20000000",

          "jmlDibayar": "10000",

          "resultsJasaRaharja": "Sukses"

        }

      }

    \]

  }

}

### 3.5. LPK — Lembar Pengajuan Klaim

#### 3.5.1. Insert LPK

- **URL:** `{BASE URL}/{Service Name}/LPK/insert`  
- **Fungsi:** Insert Rujukan  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request (contoh)**

{

  "request": {

    "t\_lpk": {

      "noSep": "0301R0011017V000015",

      "tglMasuk": "2017-10-30",

      "tglKeluar": "2017-10-30",

      "jaminan": "1",

      "poli": { "poli": "INT" },

      "perawatan": {

        "ruangRawat": "1",

        "kelasRawat": "1",

        "spesialistik": "1",

        "caraKeluar": "1",

        "kondisiPulang": "1"

      },

      "diagnosa": \[

        { "kode": "N88.0", "level": "1" },

        { "kode": "A00.1", "level": "2" }

      \],

      "procedure": \[

        { "kode": "00.82" },

        { "kode": "00.83" }

      \],

      "rencanaTL": {

        "tindakLanjut": "1",

        "dirujukKe": { "kodePPK": "" },

        "kontrolKembali": { "tglKontrol": "2017-11-10", "poli": "" }

      },

      "DPJP": "3",

      "user": "Coba Ws"

    }

  }

}

**Request (keterangan field)**

{

  "request": {

    "t\_lpk": {

      "noSep": "{nomor sep}",

      "tglMasuk": "{tanggal masuk format yyyy-mm-dd}",

      "tglKeluar": "{tanggal keluar format yyyy-mm-dd}",

      "jaminan": "{penjamin \-\> 1\. JKN}",

      "poli": { "poli": "{kode poli \-\> data di referensi poli}" },

      "perawatan": {

        "ruangRawat": "{ruang rawat \-\> data di referensi ruang rawat}",

        "kelasRawat": "{kelas rawat \-\> data di referensi kelas rawat}",

        "spesialistik": "{spesialistik \-\> data di referensi spesialistik}",

        "caraKeluar": "{cara keluar \-\> data di referensi cara keluar}",

        "kondisiPulang": "{kondisi pulang \-\> data di referensi kondisi pulang}"

      },

      "diagnosa": \[

        { "kode": "{kode diagnosa \-\> data di referensi diagnosa}",

          "level": "{level diagnosa \-\> 1.Primer 2.Sekunder}" }

      \],

      "procedure": \[

        { "kode": "{kode procedure \-\> data di referensi procedure/tindakan}" }

      \],

      "rencanaTL": {

        "tindakLanjut": "{1:Diperbolehkan Pulang, 2:Pemeriksaan Penunjang, 3:Dirujuk Ke, 4:Kontrol Kembali}",

        "dirujukKe": { "kodePPK": "{kode faskes \-\> data di referensi faskes}" },

        "kontrolKembali": {

          "tglKontrol": "{tanggal kontrol kembali format : yyyy-mm-dd}",

          "poli": "{kode poli \-\> data di referensi poli}"

        }

      },

      "DPJP": "{kode dokter dpjp \-\> data di referensi dokter}",

      "user": "{user pemakai}"

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": "0301R0011017V000015"

}

#### 3.5.2. Update LPK

- **URL:** `{BASE URL}/{Service Name}/LPK/update`  
- **Fungsi:** Update Rujukan  
- **Method:** `PUT`  
- **Content-Type:** `Application/x-www-form-urlencoded`  
- **Request:** struktur identik dengan Insert LPK (lihat 3.5.1)

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": "0301R0011017V000015"

}

#### 3.5.3. Delete LPK

- **URL:** `{BASE URL}/{Service Name}/LPK/delete`  
- **Fungsi:** Delete Rujukan  
- **Method:** `DELETE`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{ "request": { "t\_lpk": { "noSep": "0301R0011017V000015" } } }

{ "request": { "t\_lpk": { "noSep": "{nomor sep}" } } }

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": "0301R0011017V000015"

}

#### 3.5.4. Data Lembar Pengajuan Klaim

- **URL:** `{BASE URL}/{Service Name}/LPK/TglMasuk/{Parameter 1}/JnsPelayanan/{Parameter 2}`  
- **Fungsi:** (sesuai teks katalog) Pencarian data LPK  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** Tanggal Masuk — format `yyyy-MM-dd`  
- **Parameter 2:** Jenis Pelayanan (1. Inap, 2\. Jalan)

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "lpk": {

      "list": \[

        {

          "DPJP": { "dokter": { "kode": "3", "nama": "Satro Jadhit, dr" } },

          "diagnosa": {

            "list": \[

              { "level": "1", "list": { "kode": "N88.1", "nama": "Old laceration of cervix uteri" } },

              { "level": "2", "list": { "kode": "A00.1", "nama": "Cholera due to Vibrio cholerae 01, biovar eltor" } }

            \]

          },

          "jnsPelayanan": "1",

          "noSep": "0301R0011017V000014",

          "perawatan": {

            "caraKeluar": { "kode": "1", "nama": "Atas Persetujuan Dokter" },

            "kelasRawat": { "kode": "1", "nama": "VVIP" },

            "kondisiPulang": { "kode": "1", "nama": "Sembuh" },

            "ruangRawat": { "kode": "3", "nama": "Ruang Melati I" },

            "spesialistik": { "kode": "1", "nama": "Spesialis Penyakit dalam" }

          },

          "peserta": {

            "kelamin": "L",

            "nama": "123456",

            "noKartu": "0000000001231",

            "noMR": "123456",

            "tglLahir": "2008-02-05"

          },

          "poli": { "eksekutif": "0", "poli": { "kode": "INT" } },

          "procedure": {

            "list": \[

              { "list": { "kode": "00.82", "nama": "Revision of knee replacement, femoral component" } },

              { "list": { "kode": "00.83", "nama": "Revision of knee replacement, patellar component" } }

            \]

          },

          "rencanaTL": null,

          "tglKeluar": "2017-10-30",

          "tglMasuk": "2017-10-30"

        }

      \]

    }

  }

}

### 3.6. PRB — Pembuatan Rujuk Balik

#### 3.6.1. Insert PRB

- **URL:** `{BASE URL}/{Service Name}/PRB/insert`  
- **Fungsi:** Insert Rujuk Balik  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request (contoh)**

{

  "request": {

    "t\_prb": {

      "noSep": "1101R0070118V999006",

      "noKartu": "0009999979951",

      "alamat": "Jln. Medan Merdekah",

      "email": "email@gmail.com",

      "programPRB": "09",

      "kodeDPJP": "27590",

      "keterangan": "Kecapekan kerja",

      "saran": "Pasien harus olahraga bersama setiap minggu dan cuti, edukasi agar jangan disuruh kerja terus, lama lama stress.",

      "user": "1234567",

      "obat": \[

        { "kdObat": "00196120124", "signa1": "1", "signa2": "1", "jmlObat": "11" },

        { "kdObat": "00011220018", "signa1": "1", "signa2": "1", "jmlObat": "10" }

      \]

    }

  }

}

**Request (keterangan field)**

{

  "request": {

    "t\_prb": {

      "noSep": "{no sep rawat jalan}",

      "noKartu": "{nomor kartu peserta}",

      "alamat": "{alamat lengkap peserta}",

      "email": "{alamat email}",

      "programPRB": "{kode program PRB \--\> lihat referensi}",

      "kodeDPJP": "{kode DPJP \--\> lihat referensi}",

      "keterangan": "{keterangan}",

      "saran": "{saran dokter pemberi rujuk balik}",

      "user": "{user harus diisi numeric}",

      "obat": \[

        { "kdObat": "{kode obat generik \--\> lihat referensi obat generik}",

          "signa1": "{signa 1}", "signa2": "{signa 2}", "jmlObat": "{jumlah obat}" }

      \]

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "DPJP": { "kode": "27510", "nama": "Suwito, dr. Sp.PD" },

    "keterangan": "Capek Kerja",

    "noSRB": "94111924",

    "obat": {

      "list": \[

        { "jmlObat": "1", "nmObat": "Vitamin B1 (Thiamin HCl) tab 50 mg", "signa": "1 x 1" },

        { "jmlObat": "1", "nmObat": "Analog Insulin Mix Acting Inj 100 UI/ml", "signa": "1 x 1" }

      \]

    },

    "peserta": {

      "alamat": "Jl. Medan Merdekah",

      "asalFaskes": { "kode": "01691101", "nama": "Klinik KALIGANGSAS" },

      "email": "email@gmail.com",

      "kelamin": "P",

      "nama": "SITI JUBAEDAH",

      "noKartu": "000999979951",

      "noTelepon": "081234567890",

      "tglLahir": "1945-09-06"

    },

    "programPRB": "Systemic Lupus Erythematosus",

    "saran": "Pasien harus cuti setiap minggu, edukasi agar jangan disuruh kerja terus, lama lama stress..",

    "tglSRB": "2018-01-08"

  }

}

#### 3.6.2. Update PRB

- **URL:** `{BASE URL}/{Service Name}/PRB/Update`  
- **Fungsi:** Update PRB  
- **Method:** `PUT`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request (contoh)**

{

  "request": {

    "t\_prb": {

      "noSrb": "9118924",

      "noSep": "0301R0011117V000008",

      "alamat": "jl. Merdekah",

      "email": "emailkudisadap@gmail.com",

      "kodeDPJP": "271190",

      "keterangan": "Capek Kerja",

      "saran": "Pasien harus Cuti, Kecapekan Kerja dan Kerja.",

      "user": "123456",

      "obat": \[

        { "kdObat": "00196999124", "signa1": "3", "signa2": "1", "jmlObat": "5" },

        { "kdObat": "00011999918", "signa1": "3", "signa2": "1", "jmlObat": "10" }

      \]

    }

  }

}

**Request (keterangan field)**

{

  "request": {

    "t\_prb": {

      "noSrb": "{Nomor Surat Rujuk Balik (SRB)}",

      "noSep": "{nomor sep}",

      "alamat": "{alamat lengkap pasien}",

      "email": "{alamat email pasien}",

      "kodeDPJP": "{kode dokter DPJP \--\> lihat referensi}",

      "keterangan": "{keterangan pasien}",

      "saran": "{saran dari dokter DPJP}",

      "user": "{user entri harus diisi numerik}",

      "obat": \[

        { "kdObat": "{kode obat generik \--\> lihat referensi}",

          "signa1": "{signa 1}", "signa2": "{signa 2}", "jmlObat": "{jumlah obat}" }

      \]

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": "9111924"

}

#### 3.6.3. Hapus PRB

- **URL:** `{BASE URL}/{Service Name}/PRB/Delete`  
- **Fungsi:** Hapus Data PRB  
- **Method:** `DELETE`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_prb": {

      "noSrb": "91141924",

      "noSep": "0301R0011117V000008",

      "user": "123456"

    }

  }

}

{

  "request": {

    "t\_prb": {

      "noSrb": "{no Surat Rujuk Balik (SRB)}",

      "noSep": "{nomor SEP}",

      "user": "{user entri harus diisi numerik}"

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": "941111924"

}

#### Pencarian Data PRB

#### 3.6.4. Pencarian PRB by Nomor SRB

- **URL:** `{Base URL}/{Service Name}/prb/{Parameter 1}/nosep/{Parameter 2}`  
- **Fungsi:** Pencarian data PRB (Rujuk Balik) berdasarkan Nomor SRB  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** No. SRB Peserta  
- **Parameter 2:** No. SEP

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "prb": {

      "DPJP": { "kode": "275190", "nama": "Marwoto, dr. Sp.PD" },

      "noSEP": "1101R0070118V999996",

      "noSRB": "9419118",

      "obat": {

        "obat": \[

          { "jmlObat": "5", "kdObat": "00019990017",

            "nmObat": "Analog Insulin Long Acting inj 100 UI/ml",

            "signa1": "3", "signa2": "1" },

          { "jmlObat": "10", "kdObat": "00078990062",

            "nmObat": "Human Insulin Long Acting penfill 3 ml",

            "signa1": "3", "signa2": "1" }

        \]

      },

      "peserta": {

        "alamat": "Jl. Merdekah",

        "asalFaskes": { "kode": "016999901", "nama": "Klinik KALI ADEM" },

        "email": "emailkudisadap@gmail.com",

        "kelamin": "P",

        "nama": "SITI RONALDO",

        "noKartu": "0054679979951",

        "noTelepon": "089101999101",

        "tglLahir": "1949-09-06"

      },

      "programPRB": { "kode": "01 ", "nama": "Diabetes Mellitus" },

      "keterangan": "Kecapekan Kerja",

      "saran": "Pasien Harus Cuti, Kebanyakan Kerja",

      "tglSRB": "2018-01-08"

    }

  }

}

#### 3.6.5. Pencarian PRB by Tanggal SRB

- **URL:** `{Base URL}/{Service Name}/prb/tglMulai{Parameter 1}/tglAkhir{Parameter 2}`  
- **Fungsi:** Pencarian data PRB (Rujuk Balik) berdasarkan Tanggal SRB  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** Tgl. Mulai (`yyyy-mm-dd`)  
- **Parameter 2:** Tgl. Akhir (`yyyy-mm-dd`)

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "prb": {

      "list": \[

        {

          "DPJP": { "kode": "2759111", "nama": "Marwoto, dr. Sp.PD" },

          "noSEP": "1101R0070118V110086",

          "noSRB": "9419118",

          "peserta": {

            "alamat": "Jl. Merdekah",

            "email": "emailkudisadap@gmail.com",

            "nama": "SITI RONALD",

            "noKartu": "0011079979951",

            "noTelepon": "081728191919191"

          },

          "programPRB": { "kode": "01 ", "nama": "Diabetes Mellitus" },

          "keterangan": "Alergi Cuti",

          "saran": "Pasien Wajib Berlibur, Jangan Disuruh Kerja",

          "tglSRB": "2018-01-08"

        }

      \]

    }

  }

}

#### Rekap Data Peserta Potensi PRB

#### 3.6.6. Rekap Potensi PRB *(New)*

- **URL:** `{Base URL}/{Service Name}/prbpotensi/tahun/{parameter 1}/bulan/{parameter 2}`  
- **Fungsi:** Menyediakan data rekap klaim yang diajukan oleh Rumah Sakit (RS), di mana dalam klaim tersebut terdapat peserta dengan flagging Potensi PRB  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** Tahun  
- **Parameter 2:** Bulan

**Response**

{

  "response": {

    "list": \[

      {

        "NamaPeserta": "UJI COBA",

        "NomorKartu": "0001731124168",

        "NOSEP": "0112R0270125V002761",

        "TanggalPelayanan": "07/01/2025",

        "DiagnosaPotensiPRB": "E11 \- Non-insulin-dependent diabetes mellitus",

        "KategoriPenyakitPRB": "Diabetes Mellitus"

      }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

### 3.7. Referensi

Seluruh service referensi: **Method `GET`**, Format JSON, `Content-Type: application/json; charset=utf-8`.

#### 3.7.1. Diagnosa

- **URL:** `{Base URL}/{Service Name}/referensi/diagnosa/{parameter}`  
- **Fungsi:** Pencarian data diagnosa (ICD-10)  
- **Parameter:** Kode atau Nama Diagnosa

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "diagnosa": \[

      { "kode": "A04", "nama": "A04 \- Other bacterial intestinal infections" }

    \]

  }

}

#### 3.7.2. Poli

- **URL:** `{Base URL}/{Service Name}referensi/poli/{Parameter}`  
- **Fungsi:** Pencarian data poli  
- **Parameter:** Kode atau Nama Poli

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "poli": \[

      { "kode": "ICU", "nama": "Intensive Care Unit" },

      { "kode": "INT", "nama": "Poli Penyakit Dalam" },

      { "kode": "IVP", "nama": "Intravena Pydografi" }

    \]

  }

}

#### 3.7.3. Fasilitas Kesehatan

- **URL:** `{Base URL}/{Service Name}/referensi/faskes/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Pencarian data fasilitas kesehatan  
- **Parameter 1:** nama atau kode faskes  
- **Parameter 2:** Jenis Faskes (1. Faskes 1, 2\. Faskes 2/RS)

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "faskes": \[

      { "kode": "00161001", "nama": "PUSKESMAS SANGIRAN \- KAB. SIMEULUE" },

      { "kode": "00161002", "nama": "PUSKESMAS SIMEULUE \- KAB. SIMEULUE" }

    \]

  }

}

#### 3.7.4. Dokter DPJP

*(Pencarian data dokter DPJP untuk pengisian DPJP Layan)*

- **URL:** `{Base URL}/{Service Name}/referensi/dokter/pelayanan/{Parameter 1}/tglPelayanan/{Parameter 2}/Spesialis/{Parameter 3}`  
- **Parameter 1:** Jenis Pelayanan (1. Rawat Inap, 2\. Rawat Jalan)  
- **Parameter 2:** Tgl. Pelayanan/SEP (`yyyy-mm-dd`)  
- **Parameter 3:** Kode Spesialis/Subspesialis

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "31486", "nama": "Satro Jadhit, dr" },

      { "kode": "31492", "nama": "Satroni Lawa, dr" }

    \]

  }

}

#### 3.7.5. Propinsi

- **URL:** `{Base URL}/{Service Name}/referensi/propinsi`  
- **Fungsi:** Pencarian data propinsi

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "16", "nama": "Bali" },

      { "kode": "17", "nama": "Banten" }

    \]

  }

}

#### 3.7.6. Kabupaten

- **URL:** `{Base URL}/{Service Name}/referensi/kabupaten/propinsi/{parameter 1}`  
- **Fungsi:** Pencarian data kabupaten  
- **Parameter 1:** Kode Propinsi

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "0227", "nama": "KAB. BADUNG" },

      { "kode": "0230", "nama": "KAB. BANGLI" }

    \]

  }

}

#### 3.7.7. Kecamatan

- **URL:** `{Base URL}/{Service Name}/referensi/kecamatan/kabupaten/{parameter 1}`  
- **Fungsi:** Pencarian data kecamatan  
- **Parameter 1:** Kode Kabupaten

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "3139", "nama": "KUTA" },

      { "kode": "3135", "nama": "KUTA UTARA" }

    \]

  }

}

#### 3.7.8. Diagnosa Program PRB

- **URL:** `{Base URL}/{Service Name}/referensi/diagnosaprb`  
- **Fungsi:** Pencarian data diagnosa program PRB

| Kode | Nama |
| :---- | :---- |
| 01 | Diabetes Mellitus |
| 02 | Hypertensi |
| 03 | Asthma |
| 04 | Penyakit Jantung |
| 05 | PPOK (Penyakit Paru Obstruktif Kronik) |
| 06 | Schizophrenia |
| 07 | Stroke |
| 08 | Epilepsi |
| 09 | Systemic Lupus Erythematosus |

#### 3.7.9. Obat Generik Program PRB

- **URL:** `{Base URL}/{Service Name}/referensi/obatprb/{Parameter 1}`  
- **Fungsi:** Pencarian data obat generik PRB  
- **Parameter 1:** nama obat generik

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "00019100017", "nama": "Analog Insulin Long Acting inj 100 UI/ml" },

      { "kode": "00012300016", "nama": "Analog Insulin Mix Acting inj 100 UI/ml" }

    \]

  }

}

#### 3.7.10. Procedure / Tindakan *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/procedure/{Parameter}`  
- **Parameter:** nama atau kode procedure

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "procedure": \[

      { "kode": "21.05", "nama": "21.05 \- Control of epistaxis by (transantral) ligation of the maxillary artery" },

      { "kode": "382.2", "nama": "382.2 \- Chronic atticoantral suppurative otitis media" }

    \]

  }

}

#### 3.7.11. Kelas Rawat *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/kelasrawat`

| Kode | Nama |
| :---- | :---- |
| 1 | VVIP |
| 2 | VIP |
| 3 | Kelas 1 |
| 4 | Kelas 2 |
| 5 | Kelas 3 |

#### 3.7.12. Dokter *(Hanya untuk LPK — dokter dalam faskes sesuai consid)*

- **URL:** `{Base URL}/{Service Name}/referensi/dokter/{Parameter}`  
- **Parameter:** nama dokter/DPJP

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "3", "nama": "Satro Jadhit, dr" },

      { "kode": "2", "nama": "Satroni Lawa, dr" }

    \]

  }

}

#### 3.7.13. Spesialistik *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/spesialistik`

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kode": "11", "nama": "Spesialis Anestesiologi dan Reanimasi" },

      { "kode": "27", "nama": "Spesialis Forensik" },

      { "kode": "28", "nama": "Spesialis Onkologi" }

    \]

  }

}

#### 3.7.14. Ruang Rawat *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/ruangrawat`

| Kode | Nama |
| :---- | :---- |
| 3 | Ruang Melati I |
| 4 | Ruang Melati II |
| 5 | Ruang Kamboja I |
| 6 | Ruang Kamboja II |
| 9 | Ruang Bougenvile |

#### 3.7.15. Cara Keluar *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/carakeluar`

| Kode | Nama |
| :---- | :---- |
| 1 | Atas Persetujuan Dokter |
| 2 | Dirujuk |
| 3 | Atas Permintaan Sendiri |
| 4 | Meninggal |
| 5 | Lain-Lain |

#### 3.7.16. Pasca Pulang *(Hanya untuk LPK)*

- **URL:** `{Base URL}/{Service Name}/referensi/pascapulang`

| Kode | Nama |
| :---- | :---- |
| 1 | Sembuh |
| 2 | Dirujuk |
| 3 | Pulang Paksa |
| 4 | Meninggal |
| 5 | Lain-Lain |

### 3.8. Rencana Kontrol / SPRI

Semua service: Format JSON, `Content-Type: Application/x-www-form-urlencoded`.

#### Struktur `formPRB` (dipakai pada Rencana Kontrol v2)

`kdStatusPRB` \= kode penyakit PRB: `01` Diabetes Melitus, `02` Hipertensi, `03` Asma, `04` Penyakit Jantung, `05` PPOK, `06` Skizofrenia, `07` Stroke, `08` Epilepsi, `09` SLE.

| Field | Berlaku utk kdStatusPRB | Rentang nilai (atau `null`) |
| :---- | :---- | :---- |
| `HBA1C` | 01 | 0.1 s.d. 15 |
| `GDP` | 01, 07 | 10 s.d. 500 |
| `GD2JPP` | 01 | 10 s.d. 500 |
| `eGFR` | 01, 02 | 5 s.d. 150 |
| `TD_Sistolik` | 01, 07 | 20 s.d. 200 |
| `TD_Diastolik` | 01, 07 | 20 s.d. 200 |
| `LDL` | 01, 07 | 20 s.d. 500 |
| `Rata_TD_Sistolik` | 02, 04 | 20 s.d. 200 |
| `Rata_TD_Diastolik` | 02, 04 | 20 s.d. 200 |
| `JantungKoroner` | 02 | 0 atau 1 |
| `Stroke` | 02 | 0 atau 1 |
| `VaskularPerifer` | 02 | 0 atau 1 |
| `Aritmia` | 02, 04 | 0 atau 1 |
| `AtrialFibrilasi` | 02 | 0 atau 1 |
| `NadiIstirahat` | 04 | 20 s.d. 200 |
| `SesakNapas3Bulan` | 04 | 0 atau 1 |
| `NyeriDada3Bulan` | 04 | 0 atau 1 |
| `SesakNapasAktivitas` | 04 | 0 atau 1 |
| `NyeriDadaAktivitas` | 04 | 0 atau 1 |
| `Terkontrol` | 03 | 0 atau 1 |
| `Gejala2xMinggu` | 03 | 0 atau 1 |
| `BangunMalam` | 03 | 0 atau 1 |
| `KeterbatasanFisik` | 03 | 0 atau 1 |
| `FungsiParu` | 03 | 0 s.d. 100 |
| `SkorMMRC` | 05 | 0 s.d. 40 |
| `Eksaserbasi1Tahun` | 05 | 0 atau 1 |
| `MampuAktivitas` | 05 | 0 atau 1 |
| `Epileptik6Bulan` | 08 | 0 atau 1 |
| `EfekSampingOAB` | 08 | 0 atau 1 |
| `HamilMenyusui` | 08 | 0 atau 1 |
| `Remisi` | 06 | 0 s.d. 100 |
| `TerapiRumatan` | 06 | 0 atau 1 |
| `Usia` | 06 | 1 s.d. 100 |
| `AsamUrat` | 07 | 0.1 s.d. 20 |
| `RemisiSLE` | 09 | 0 s.d. 100 |
| `Hamil` | 09 | 0 atau 1 |

#### 3.8.1. Insert Rencana Kontrol

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/insert`  
- **Method:** `POST`

**Request**

{

  "request": {

    "noSEP": "0301R0111018V000006",

    "kodeDokter": "12345",

    "poliKontrol": "INT",

    "tglRencanaKontrol": "2021-03-20",

    "user": "ws"

  }

}

{

  "request": {

    "noSEP": "{nomor SEP}",

    "kodeDokter": "{kode dokter}",

    "poliKontrol": "{kode poli}",

    "tglRencanaKontrol": "{Rawat Jalan: tanggal rencana kontrol (yyyy-MM-dd). Rawat Inap: tanggal SPRI (yyyy-MM-dd)}",

    "user": "{user pembuat rencana kontrol}"

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "noSuratKontrol": "0301R0110520K000013",

    "tglRencanaKontrol": "2020-05-15",

    "namaDokter": "Dr. John Wick",

    "noKartu": "0001328186441",

    "nama": "ARIS",

    "kelamin": "Laki-laki",

    "tglLahir": "1947-12-31"

  }

}

#### 3.8.2. Update Rencana Kontrol

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/Update`  
- **Method:** `PUT`

**Request**

{

  "request": {

    "noSuratKontrol": "0301R0110321K000002",

    "noSEP": "0301R0111018V000006",

    "kodeDokter": "11111",

    "poliKontrol": "INT",

    "tglRencanaKontrol": "2021-03-18",

    "user": "coba"

  }

}

{

  "request": {

    "noSuratKontrol": "{nomor surat kontrol}",

    "noSEP": "{nomor SEP}",

    "kodeDokter": "{kode dokter}",

    "poliKontrol": "{kode poli}",

    "tglRencanaKontrol": "{tanggal rencana kontrol, format: yyyy-MM-dd}",

    "user": "{user pembuat rencana kontrol}"

  }

}

**Response:** sama dengan 3.8.1.

#### 3.8.3. Insert Rencana Kontrol v2 *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/v2/Insert`  
- **Method:** `POST`

**Request**

{

  "request": {

    "noSEP": "0301R0111018V000006",

    "kodeDokter": "12345",

    "poliKontrol": "INT",

    "tglRencanaKontrol": "2021-03-20",

    "user": "ws",

    "formPRB": {

      "kdStatusPRB": "07",

      "data": {

        "HBA1C": null, "GDP": 78, "GD2JPP": null, "eGFR": null,

        "TD\_Sistolik": 90, "TD\_Diastolik": 90, "LDL": 20,

        "Rata\_TD\_Sistolik": null, "Rata\_TD\_Diastolik": null,

        "JantungKoroner": null, "Stroke": null, "VaskularPerifer": null,

        "Aritmia": null, "AtrialFibrilasi": null, "NadiIstirahat": null,

        "SesakNapas3Bulan": null, "NyeriDada3Bulan": null,

        "SesakNapasAktivitas": null, "NyeriDadaAktivitas": null,

        "Terkontrol": null, "Gejala2xMinggu": null, "BangunMalam": null,

        "KeterbatasanFisik": null, "FungsiParu": null, "SkorMMRC": null,

        "Eksaserbasi1Tahun": null, "MampuAktivitas": null,

        "Epileptik6Bulan": null, "EfekSampingOAB": null, "HamilMenyusui": null,

        "Remisi": null, "TerapiRumatan": null, "Usia": null,

        "AsamUrat": 0.1, "RemisiSLE": null, "Hamil": null

      }

    }

  }

}

Keterangan field `formPRB.data` — lihat [Struktur formPRB](#formprb) di atas.

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "noSuratKontrol": "0301R0110520K000013",

    "tglRencanaKontrol": "2020-05-15",

    "namaDokter": "Dr. John Wick",

    "noKartu": "0001328186441",

    "nama": "ARIS",

    "kelamin": "Laki-laki",

    "tglLahir": "1947-12-31",

    "namaDiagnosa": "I60 \- Subarachnoid haemorrhage",

    "formPRB": { "kdStatusPRB": "07", "data": { "...": "seluruh field formPRB" } }

  }

}

#### 3.8.4. Update Rencana Kontrol v2 *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/v2/Update`  
- **Method:** `PUT`

**Request**

{

  "request": {

    "noSuratKontrol": "0301R0110321K000002",

    "noSEP": "0301R0111018V000006",

    "kodeDokter": "11111",

    "poliKontrol": "INT",

    "tglRencanaKontrol": "2021-03-18",

    "user": "coba",

    "formPRB": { "kdStatusPRB": "07", "data": { "...": "sama seperti Insert v2" } }

  }

}

**Response:** sama dengan 3.8.3.

#### 3.8.5. Hapus Rencana Kontrol *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/Delete`  
- **Method:** `DELETE`

**Request**

{

  "request": {

    "t\_suratkontrol": {

      "noSuratKontrol": "0301R0010320K000004",

      "user": "xxx"

    }

  }

}

**Response**

{ "metaData": { "code": "200", "message": "Sukses" }, "response": null }

#### 3.8.6. Insert SPRI *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/InsertSPRI`  
- **Method:** `POST`

**Request**

{

  "request": {

    "noKartu": "0001116500714",

    "kodeDokter": "31537",

    "poliKontrol": "BED",

    "tglRencanaKontrol": "2021-04-13",

    "user": "sss"

  }

}

{

  "request": {

    "noKartu": "{nomor Kartu}",

    "kodeDokter": "{kode dokter}",

    "poliKontrol": "{poli kontrol}",

    "tglRencanaKontrol": "{tgl rencana kontrol, format: yyyy-MM-dd}",

    "user": "{user pembuat spri}"

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "noSPRI": "0301R0110421K000002",

    "tglRencanaKontrol": "2021-04-20",

    "namaDokter": "Dr.Yahya Marpaung,SpB, FINACS",

    "noKartu": "0001116500714",

    "nama": "M AMRU",

    "kelamin": "Laki-Laki",

    "tglLahir": "1997-12-16",

    "namaDiagnosa": null

  }

}

#### 3.8.7. Update SPRI *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/UpdateSPRI`  
- **Method:** `PUT`

**Request**

{

  "request": {

    "noSPRI": "0301R0110421K000116",

    "kodeDokter": "31537",

    "poliKontrol": "ANA",

    "tglRencanaKontrol": "2021-04-13",

    "user": "cobdda"

  }

}

{

  "request": {

    "noSPRI": "{nomor SPRI}",

    "kodeDokter": "{kode dokter}",

    "poliKontrol": "{poli kontrol}",

    "tglRencanaKontrol": "{tgl rencana kontrol, format: yyyy-MM-dd}",

    "user": "{user pembuat spri}"

  }

}

**Response:** sama struktur dengan 3.8.6 (contoh `tglRencanaKontrol` \= `2021-04-22`).

#### 3.8.8. Cari SEP *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/nosep/{parameter}`  
- **Fungsi:** Melihat data SEP untuk keperluan rencana kontrol  
- **Method:** `GET`  
- **Parameter:** Nomor SEP Peserta

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "noSep": "0301R0010819V006059",

    "tglSep": "2019-10-17",

    "jnsPelayanan": "Rawat Jalan",

    "poli": "HDL \- HEMODIALISA",

    "diagnosa": "Z49.1 \- Extracorporeal dialysis",

    "peserta": {

      "noKartu": "0000018965349",

      "nama": "RASBEN",

      "tglLahir": "1957-11-10",

      "kelamin": "L",

      "hakKelas": "-"

    },

    "provUmum": { "kdProvider": "03100202", "nmProvider": "KAMPUNG TELENG" },

    "provPerujuk": {

      "kdProviderPerujuk": "03100202",

      "nmProviderPerujuk": "KAMPUNG TELENG",

      "asalRujukan": "1",

      "noRujukan": "031002020619P000413",

      "tglRujukan": "2019-10-17"

    }

  }

}

#### 3.8.9. Cari Nomor Surat Kontrol *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/noSuratKontrol/{parameter}`  
- **Fungsi:** Melihat data SEP untuk keperluan rencana kontrol  
- **Method:** `GET`  
- **Parameter:** Nomor Surat Kontrol Peserta

**Response**

{

  "response": {

    "noSuratKontrol": "0301R0111125K000002",

    "tglRencanaKontrol": "2025-11-25",

    "tglTerbit": "2025-11-18",

    "jnsKontrol": "2",

    "poliTujuan": "BED",

    "namaPoliTujuan": "BEDAH",

    "kodeDokter": "31348",

    "namaDokter": "CIiNatXXAXSkrIrPId,ManFs.SDDMe",

    "flagKontrol": "False",

    "kodeDokterPembuat": "31348",

    "namaDokterPembuat": "CIiNatXXAXSkrIrPId,ManFs.SDDMe",

    "namaJnsKontrol": "Kontrol",

    "sep": {

      "noSep": "0301R0110725V000006",

      "tglSep": "2025-07-30",

      "jnsPelayanan": "Rawat Jalan",

      "poli": "BED \- BEDAH",

      "diagnosa": "E10 \- Insulin-dependent diabetes mellitus",

      "peserta": {

        "noKartu": "0002482505324",

        "nama": "ARMSTIOFIALR",

        "tglLahir": "1983-09-07",

        "kelamin": "P",

        "hakKelas": "-"

      },

      "provUmum": { "kdProvider": "10210901", "nmProvider": "KERTASEMAYA" },

      "provPerujuk": {

        "kdProviderPerujuk": "0050B107",

        "nmProviderPerujuk": "Klinik Sehat Gajah Mada",

        "asalRujukan": "1",

        "noRujukan": "0050B1070924P000001",

        "tglRujukan": "2025-10-01"

      }

    },

    "formPRB": { "kdStatusPRB": null, "data": { "...": "seluruh field formPRB bernilai null" } }

  },

  "metaData": { "code": "200", "message": "Sukses" }

}

**Catatan:** Ketika pembuatan SPRI atau jenis kontrol `1`, tidak ada referensi nomor SEP asalnya, jadi field response `sep` kosong/null. Sedangkan jika pembuatan surat kontrol atau jenis kontrol `2`, field response `sep` akan terisi karena terdapat referensi nomor SEP asal ketika pembuatan surat kontrol tersebut.

#### 3.8.10. Data Nomor Surat Kontrol Berdasarkan No Kartu *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/ListRencanaKontrol/Bulan/{parameter 1}/Tahun/{parameter 2}/Nokartu/{parameter 3}/filter/{parameter 4}`  
- **Fungsi:** Data Rencana Kontrol By No Kartu  
- **Method:** `GET`  
- **Parameter 1:** Bulan (contoh: Januari \=\> `01`)  
- **Parameter 2:** Tahun  
- **Parameter 3:** Nomor Kartu  
- **Parameter 4:** Filter — `1`: tanggal entri, `2`: tanggal rencana kontrol

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      {

        "noSuratKontrol": "0117R0770122K000004",

        "jnsPelayanan": "Rawat Inap",

        "jnsKontrol": "2",

        "namaJnsKontrol": "Surat Kontrol",

        "tglRencanaKontrol": "2022-01-06",

        "tglTerbitKontrol": "2022-01-05",

        "noSepAsalKontrol": "0117R0770122V000003",

        "poliAsal": "INT",

        "namaPoliAsal": "-",

        "poliTujuan": "INT",

        "namaPoliTujuan": "PENYAKIT DALAM",

        "tglSEP": "2022-01-04",

        "kodeDokter": "296676",

        "namaDokter": "ABD KADIR",

        "noKartu": "0002035874204",

        "nama": "ANI AZKIA",

        "terbitSEP": "Belum"

      }

    \]

  }

}

#### 3.8.11. Data Nomor Surat Kontrol *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/ListRencanaKontrol/tglAwal/{parameter 1}/tglAkhir/{parameter 2}/filter/{parameter 3}`  
- **Fungsi:** Data Rencana Kontrol  
- **Method:** `GET`  
- **Parameter 1:** Tanggal awal, format `yyyy-MM-dd`  
- **Parameter 2:** Tanggal akhir, format `yyyy-MM-dd`  
- **Parameter 3:** Filter — `1`: tanggal entri, `2`: tanggal rencana kontrol

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      {

        "noSuratKontrol": "0301R0110321K000002",

        "jnsPelayanan": "Rawat Jalan",

        "jnsKontrol": "2",

        "namaJnsKontrol": "Surat Kontrol",

        "tglRencanaKontrol": "2021-03-18",

        "tglTerbitKontrol": "2021-03-16",

        "noSepAsalKontrol": "0301R0111018V000006",

        "poliAsal": "INT",

        "namaPoliAsal": "PENYAKIT DALAM",

        "poliTujuan": "INT",

        "namaPoliTujuan": "PENYAKIT DALAM",

        "tglSEP": "2021-03-16",

        "kodeDokter": "31479",

        "namaDokter": "Prof.dr.Yulius,SpPD, KGEH",

        "noKartu": "0001882053808",

        "nama": "mela handayani"

      }

    \]

  }

}

#### 3.8.12. Data Poli/Spesialistik *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/ListSpesialistik/JnsKontrol/{parameter 1}/nomor/{parameter 2}/TglRencanaKontrol/{parameter 3}`  
- **Method:** `GET`  
- **Parameter 1:** Jenis kontrol — `1`: SPRI, `2`: Rencana Kontrol  
- **Parameter 2:** Nomor — jika jenis kontrol `1` diisi nomor kartu; jika `2` diisi nomor SEP  
- **Parameter 3:** Tanggal rencana kontrol, format `yyyy-MM-dd`

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kodePoli": "004", "namaPoli": "Alergi-Immunologi Klinik ", "kapasitas": "30", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" },

      { "kodePoli": "005", "namaPoli": "Gastroenterologi-Hepatologi ", "kapasitas": "12", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" },

      { "kodePoli": "008", "namaPoli": "Hematologi \- Onkologi Medik ", "kapasitas": "24", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" },

      { "kodePoli": "013", "namaPoli": "Reumatologi ", "kapasitas": "24", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" },

      { "kodePoli": "015", "namaPoli": "Kardiovaskular ", "kapasitas": "24", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" },

      { "kodePoli": "023", "namaPoli": "obstetri ginekologi sosial", "kapasitas": "12", "jmlRencanaKontroldanRujukan": "0", "persentase": "0.00" }

    \]

  }

}

#### 3.8.13. Data Dokter *(New)*

- **URL:** `{BASE URL}/{Service Name}/RencanaKontrol/JadwalPraktekDokter/JnsKontrol/{parameter 1}/KdPoli/{parameter 2}/TglRencanaKontrol/{parameter 3}`  
- **Method:** `GET`  
- **Parameter 1:** Jenis kontrol — `1`: SPRI, `2`: Rencana Kontrol  
- **Parameter 2:** Kode poli  
- **Parameter 3:** Tanggal rencana kontrol, format `yyyy-MM-dd`

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      { "kodeDokter": "31528", "namaDokter": "Dr.John Wick", "jadwalPraktek": "16:00 \- 18:00", "kapasitas": "12" },

      { "kodeDokter": "31348", "namaDokter": "Dr. Luffy", "jadwalPraktek": "10:00 \- 12:00", "kapasitas": "12" }

    \]

  }

}

### 3.9. Rujukan

#### Cari Rujukan

 **Struktur objek `peserta` pada response rujukan** (dipakai berulang):

"peserta": {

  "cob": { "nmAsuransi": null, "noAsuransi": null, "tglTAT": null, "tglTMT": null },

  "hakKelas": { "keterangan": "KELAS I", "kode": "1" },

  "informasi": { "dinsos": null, "noSKTM": null, "prolanisPRB": null },

  "jenisPeserta": { "keterangan": "PENERIMA PENSIUN PNS", "kode": "15" },

  "mr": { "noMR": "298036", "noTelepon": null },

  "nama": "MUSDIWAR,BA",

  "nik": null,

  "noKartu": "0000416382632",

  "pisa": "2",

  "provUmum": { "kdProvider": "03010701", "nmProvider": "SITEBA" },

  "sex": "L",

  "statusPeserta": { "keterangan": "AKTIF", "kode": "0" },

  "tglCetakKartu": "2017-11-13",

  "tglLahir": "1938-08-31",

  "tglTAT": "2038-08-31",

  "tglTMT": "1996-08-20",

  "umur": {

    "umurSaatPelayanan": "78 tahun ,6 bulan ,6 hari",

    "umurSekarang": "79 tahun ,3 bulan ,18 hari"

  }

}

#### 3.9.1. Rujukan Berdasarkan Nomor Rujukan

Semua: `GET`, JSON, `Content-Type: application/json; charset=utf-8`, **Parameter:** Nomor Rujukan.

| Sumber | URL |
| :---- | :---- |
| PCare | `{BASE URL}/{Service Name}/Rujukan/{parameter}` |
| Rumah Sakit | `{BASE URL}/{Service Name}/Rujukan/RS/{parameter}` |

**Response (PCare)**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "rujukan": {

      "diagnosa": { "kode": "N40", "nama": "Hyperplasia of prostate" },

      "keluhan": "kencing tidak puas",

      "noKunjungan": "030107010217Y001465",

      "pelayanan": { "kode": "2", "nama": "Rawat Jalan" },

      "peserta": { "...": "lihat struktur objek peserta di atas" },

      "poliRujukan": { "kode": "URO", "nama": "UROLOGI" },

      "provPerujuk": { "kode": "03010701", "nama": "SITEBA" },

      "tglKunjungan": "2017-02-25"

    }

  }

}

**Response (Rumah Sakit)**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "rujukan": {

      "diagnosa": { "kode": "I21.9", "nama": "Acute myocardial infarction, unspecified" },

      "keluhan": "",

      "noKunjungan": "0304R0050217A000079",

      "pelayanan": { "kode": "1", "nama": "Rawat Inap" },

      "peserta": {

        "hakKelas": { "keterangan": "KELAS III", "kode": "3" },

        "jenisPeserta": { "keterangan": "PBI (APBN)", "kode": "21" },

        "mr": { "noMR": "971430", "noTelepon": null },

        "nama": "MUHAMMAD JUSAR",

        "nik": "1106081301530001",

        "noKartu": "0105986780439",

        "pisa": "1",

        "provUmum": { "kdProvider": "03050301", "nmProvider": "BASO" },

        "sex": "L",

        "statusPeserta": { "keterangan": "AKTIF", "kode": "0" },

        "tglCetakKartu": "2017-11-13",

        "tglLahir": "1953-07-01",

        "tglTAT": "2053-07-01",

        "tglTMT": "2013-01-01",

        "umur": {

          "umurSaatPelayanan": "63 tahun ,7 bulan ,23 hari",

          "umurSekarang": "64 tahun ,4 bulan ,12 hari"

        }

      },

      "poliRujukan": { "kode": "", "nama": "" },

      "provPerujuk": { "kode": "0304R005", "nama": "RSI IBNU SINA" },

      "tglKunjungan": "2017-02-24"

    }

  }

}

#### 3.9.2. Rujukan Berdasarkan Nomor Kartu (1 Record)

Semua: `GET`, JSON, `Content-Type: application/json; charset=utf-8`, **Parameter:** Nomor Kartu.

| Sumber | URL |
| :---- | :---- |
| PCare | `{BASE URL}/{Service Name}/Rujukan/Peserta/{parameter}` |
| Rumah Sakit | `{BASE URL}/{Service Name}/Rujukan/RS/Peserta/{parameter}` |

**Response:** struktur sama dengan 3.9.1 (`response.rujukan` berupa objek tunggal).

#### 3.9.3. Rujukan Berdasarkan Nomor Kartu (Multi Record)

Semua: `GET`, JSON, `Content-Type: application/json; charset=utf-8`, **Parameter:** Nomor Kartu.

| Sumber | URL |
| :---- | :---- |
| PCare | `{BASE URL}/{Service Name}/Rujukan/List/Peserta/{parameter}` |
| Rumah Sakit | `{BASE URL}/{Service Name}/Rujukan/RS/List/Peserta/{parameter}` |

**Response:** sama dengan 3.9.1, namun `response.rujukan` berupa **array** `[ { ... } ]`.

#### Pembuatan Rujukan

#### 3.9.4. Insert Rujukan

- **URL:** `{BASE URL}/{Service Name}/Rujukan/insert`  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_rujukan": {

      "noSep": "0301R0011017V000014",

      "tglRujukan": "2017-11-08",

      "ppkDirujuk": "0301R002",

      "jnsPelayanan": "1",

      "catatan": "test",

      "diagRujukan": "A00.1",

      "tipeRujukan": "1",

      "poliRujukan": "INT",

      "user": "Coba Ws"

    }

  }

}

{

  "request": {

    "t\_rujukan": {

      "noSep": "{nomor sep}",

      "tglRujukan": "{tanggal rujukan format : yyyy-mm-dd}",

      "ppkDirujuk": "{faskes dirujuk \-\> data di referensi faskes}",

      "jnsPelayanan": "{jenis pelayanan \-\> 1.R.Inap 2.R.Jalan}",

      "catatan": "{catatan rujukan}",

      "diagRujukan": "{kode diagnosa rujukan \-\> data di referensi diagnosa}",

      "tipeRujukan": "{tipe rujukan \-\> 0.penuh, 1.Partial 2.rujuk balik}",

      "poliRujukan": "{kode poli rujukan \-\> data di referensi poli}",

      "user": "{user pemakai}"

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "rujukan": {

      "AsalRujukan": { "kode": "0301R001", "nama": "RSUP DR M JAMIL PADANG" },

      "diagnosa": { "kode": "A00.1", "nama": "A00.1 \- Cholera due to Vibrio cholerae 01, biovar eltor" },

      "noRujukan": "0301R0011117B001126",

      "peserta": {

        "asuransi": "-",

        "hakKelas": null,

        "jnsPeserta": "PNS PUSAT",

        "kelamin": "Laki-Laki",

        "nama": "ZIYADUL",

        "noKartu": "0000000110156",

        "noMr": "123456",

        "tglLahir": "2008-02-05"

      },

      "poliTujuan": { "kode": "INT", "nama": "Poli Penyakit Dalam" },

      "tglRujukan": "2017-11-08",

      "tujuanRujukan": { "kode": "0301R002", "nama": "RS JIWA ULU GADUT" }

    }

  }

}

**Catatan:** untuk tipe rujukan `1` maka response adalah `null`.

#### 3.9.5. Update Rujukan

- **URL:** `{BASE URL}/{Service Name}/Rujukan/update`  
- **Method:** `PUT`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_rujukan": {

      "noRujukan": "0301R0011117B000014",

      "ppkDirujuk": "0301R002",

      "tipe": "0",

      "jnsPelayanan": "1",

      "catatan": "test 3",

      "diagRujukan": "A00.1",

      "tipeRujukan": "1",

      "poliRujukan": "INT",

      "user": "Coba Ws"

    }

  }

}

{

  "request": {

    "t\_rujukan": {

      "noRujukan": "{nomor rujukan}",

      "ppkDirujuk": "{faskes dirujuk \-\> data di referensi faskes}",

      "tipe": "{tipe rujukan \-\> 0.penuh, 1.Partial 2.rujuk balik}",

      "jnsPelayanan": "{jenis pelayanan \-\> 1.R.Inap 2.R.Jalan}",

      "catatan": "{catatan rujukan}",

      "diagRujukan": "{kode diagnosa rujukan \-\> data di referensi diagnosa}",

      "tipeRujukan": "{tipe rujukan \-\> 0.penuh, 1.Partial 2.rujuk balik}",

      "poliRujukan": "{kode poli rujukan \-\> data di referensi poli}",

      "user": "{user pemakai}"

    }

  }

}

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011117B000014" }

#### 3.9.6. Delete Rujukan

- **URL:** `{BASE URL}/{Service Name}/Rujukan/delete`  
- **Method:** `DELETE`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{ "request": { "t\_rujukan": { "noRujukan": "0301R0011117B000015", "user": "Coba Ws" } } }

{ "request": { "t\_rujukan": { "noRujukan": "{nomor rujukan}", "user": "{user pemakai}" } } }

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011117B000014" }

#### 3.9.7. Insert Rujukan Khusus *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/Khusus/insert`  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "noRujukan": "0301U0331019P003283",

  "diagnosa": \[ { "kode": "P;N18" }, { "kode": "S;N18.1" } \],

  "procedure": \[ { "kode": "39.95" } \],

  "user": "Coba Ws"

}

{

  "noRujukan": "{norujukan}",

  "diagnosa": \[ { "kode": "{primer/sekunder};{kodediagnosa}" } \],

  "procedure": \[ { "kode": "{kodeprocedure}" } \],

  "user": "{user ws}"

}

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "rujukan": {

      "norujukan": "0301U0331019P003283",

      "nokapst": "0000016553957",

      "nmpst": "MUZNI MUKHTAR",

      "diagppk": "Z49.1",

      "tglrujukan\_awal": "2021-06-20",

      "tglrujukan\_berakhir": "2021-09-17"

    }

  }

}

#### 3.9.8. Delete Rujukan Khusus *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/Khusus/delete`  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_rujukan": {

      "idRujukan": "98865",

      "noRujukan": "0301U0331019P003283",

      "user": "Coba Ws"

    }

  }

}

{

  "request": {

    "t\_rujukan": {

      "idRujukan": "{id rujukan}",

      "noRujukan": "{nomor rujukan}",

      "user": "{user ws}"

    }

  }

}

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "98865" }

#### 3.9.9. List Rujukan Khusus *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/Khusus/List/Bulan/{parameter 1}/Tahun/{parameter 2}`  
- **Fungsi:** Data Khusus  
- **Method:** `GET`  
- **Parameter 1:** Bulan (1–12)  
- **Parameter 2:** Tahun (4 digit)

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "rujukan": \[

      {

        "idrujukan": "98866",

        "norujukan": "0301U0331019P003283",

        "nokapst": "0000016553957",

        "nmpst": "MUZNI MUKHTAR",

        "diagppk": "N18",

        "tglrujukan\_awal": "2021-03-22",

        "tglrujukan\_berakhir": "2021-06-19"

      }

    \]

  }

}

#### 3.9.10. Insert Rujukan 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/2.0/insert`  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_rujukan": {

      "noSep": "0301R0010321V000003",

      "tglRujukan": "2021-03-18",

      "tglRencanaKunjungan": "2021-03-19",

      "ppkDirujuk": "03010402",

      "jnsPelayanan": "1",

      "catatan": "test",

      "diagRujukan": "A15",

      "tipeRujukan": "2",

      "poliRujukan": "",

      "user": "Coba Ws"

    }

  }

}

{

  "request": {

    "t\_rujukan": {

      "noSep": "{nomor sep}",

      "tglRujukan": "{tanggal rujukan, format : yyyy-MM-dd}",

      "tglRencanaKunjungan": "{tanggal rencana kunjungan, format : yyyy-MM-dd}",

      "ppkDirujuk": "{kode faskes, 8 digit}",

      "jnsPelayanan": "{1-\> rawat inap, 2-\> rawat jalan}",

      "catatan": "{catatan}",

      "diagRujukan": "{kode diagnosa}",

      "tipeRujukan": "{0-\>Penuh, 1-\>Partial, 2-\>balik PRB}",

      "poliRujukan": "{kosong untuk tipe rujukan 2, harus diisi jika 0 atau 1}",

      "user": "{user ws}"

    }

  }

}

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "rujukan": {

      "AsalRujukan": { "kode": "0301R001d", "nama": "RSUP DR M JAMIL PADANG" },

      "diagnosa": {

        "kode": "A15",

        "nama": "A15 \- Respiratory tuberculosis, bacteriologically and histologically confirmed"

      },

      "noRujukan": "0301R0010321B000012",

      "peserta": {

        "asuransi": "-",

        "hakKelas": null,

        "jnsPeserta": "PBI (APBD)",

        "kelamin": "Laki-Laki",

        "nama": "FADLAN LISMI AZIZ",

        "noKartu": "0001329783085",

        "noMr": "00754610",

        "tglLahir": "2006-02-20"

      },

      "poliTujuan": { "kode": "", "nama": "" },

      "tglBerlakuKunjungan": "2021-06-16",

      "tglRencanaKunjungan": "2021-03-19",

      "tglRujukan": "2021-03-18",

      "tujuanRujukan": { "kode": "03010402", "nama": "PEGAMBIRAN" }

    }

  }

}

#### 3.9.11. Update Rujukan 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/2.0/Update`  
- **Method:** `PUT`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "request": {

    "t\_rujukan": {

      "noRujukan": "0301R0010321V000003",

      "tglRujukan": "2021-03-18",

      "tglRencanaKunjungan": "2021-03-19",

      "ppkDirujuk": "03010402",

      "jnsPelayanan": "1",

      "catatan": "test",

      "tipeRujukan": "2",

      "diagRujukan": "A15",

      "poliRujukan": "",

      "user": "Coba Ws"

    }

  }

}

> `tipeRujukan`: 0 Penuh, 1 Partial, 2 balik PRB. `poliRujukan` dikosongkan untuk tipe rujukan 2\.

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011117B000014" }

#### 3.9.12. List Spesialistik Rujukan *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/ListSpesialistik/PPKRujukan/{parameter 1}/TglRujukan/{parameter 2}`  
- **Fungsi:** Data Spesialistik  
- **Method:** `GET`  
- **Parameter 1:** Kode PPK Rujukan (8 digit)  
- **Parameter 2:** Tanggal rujukan, format `yyyy-MM-dd`

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "list": \[

      { "kodeSpesialis": "005", "namaSpesialis": "Gastroenterologi-Hepatologi ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "006", "namaSpesialis": "Geriatri ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "007", "namaSpesialis": "Ginjal-Hipertensi ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "008", "namaSpesialis": "Hematologi \- Onkologi Medik ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "010", "namaSpesialis": "Endokrin-Metabolik-Diabetes", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "017", "namaSpesialis": "Bedah Onkologi ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "018", "namaSpesialis": "Bedah Digestif ", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "020", "namaSpesialis": "fetomaternal", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" },

      { "kodeSpesialis": "021", "namaSpesialis": "onkologi ginekologi", "kapasitas": "0", "jumlahRujukan": "0", "persentase": "0,00" }

    \]

  }

}

#### 3.9.13. List Sarana *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/ListSarana/PPKRujukan/{parameter 1}`  
- **Fungsi:** Data Sarana  
- **Method:** `GET`  
- **Parameter 1:** Kode PPK Rujukan (8 digit)

**Response** (daftar kode sarana)

| kodeSarana | namaSarana |
| :---- | :---- |
| 1 | Rekam Medik |
| 2 | Laboratorium |
| 3 | Radiologi |
| 4 | CT Scan |
| 12 | CT Scan Kepala leher |
| 5 | MRI/Magnetic Resonance Imaging |
| 25 | Venografi |
| 6 | Hemodialisa |
| 7 | Farmasi |
| 8 | Pelayanan Darah |
| 10 | Pemulasaran Jenasah |
| 13 | MRI Kepala leher |
| 15 | USG (Doppler) daerah leher |
| 58 | BNO IVP |
| 9 | Ambulan |
| 11 | Radiografi konvensional |
| 14 | Dakriosistografi (kelenjar air mata) |

#### 3.9.14. List Rujukan Keluar RS *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/Keluar/List/tglMulai/{Parameter 1}/tglAkhir/{Parameter 2}`  
- **Fungsi:** List Data Rujukan Keluar RS  
- **Method:** `GET`  
- **Parameter 1:** Tanggal Mulai  
- **Parameter 2:** Tanggal Akhir

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      {

        "noRujukan": "1828R0011221B000001",

        "tglRujukan": "2021-12-06",

        "jnsPelayanan": "2",

        "noSep": "1828r0011221v000001",

        "noKartu": "0002035020396",

        "nama": "SUSANTI",

        "ppkDirujuk": "1820R001",

        "namaPpkDirujuk": "RSUD SAWERIGADING PALOPO"

      },

      {

        "noRujukan": "1828R0011221B000006",

        "tglRujukan": "2021-12-08",

        "jnsPelayanan": "2",

        "noSep": "1828R0011221V000013",

        "noKartu": "0002059334728",

        "nama": "MARINGAN HALOMOAN NAPITUPULU",

        "ppkDirujuk": "0345R001",

        "namaPpkDirujuk": "RSU INCO SOROWAKO"

      }

    \]

  }

}

#### 3.9.15. Data Rujukan Keluar RS Berdasarkan Nomor Rujukan *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/Keluar/{Parameter 1}`  
- **Fungsi:** Get Data Detail Rujukan Keluar RS Berdasarkan Nomor Rujukan  
- **Method:** `GET`  
- **Parameter 1:** Nomor Rujukan

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "rujukan": {

      "noRujukan": "1828R0011221B000001",

      "noSep": "1828r0011221v000001",

      "noKartu": "0002035020396",

      "nama": "SUSANTI",

      "kelasRawat": "3",

      "kelamin": "P",

      "tglLahir": "1988-04-08",

      "tglSep": "2021-12-06",

      "tglRujukan": "2021-12-06",

      "tglRencanaKunjungan": "2021-12-06",

      "ppkDirujuk": "1820R001",

      "namaPpkDirujuk": "RSUD SAWERIGADING PALOPO",

      "jnsPelayanan": "2",

      "catatan": "TES DEVELOPMENT",

      "diagRujukan": "C46.0",

      "namaDiagRujukan": "Kaposi's sarcoma of skin",

      "tipeRujukan": "0",

      "namaTipeRujukan": "Rujukan Penuh",

      "poliRujukan": "OBG",

      "namaPoliRujukan": "OBGYN"

    }

  }

}

#### 3.9.16. Data Jumlah SEP Rujukan *(New)*

- **URL:** `{BASE URL}/{Service Name}/Rujukan/JumlahSEP/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Get Data Jumlah SEP yang terbentuk berdasarkan No Rujukan yang masuk ke RS  
- **Method:** `GET`  
- **Parameter 1:** Jenis Rujukan — `1`: FKTP, `2`: FKRTL  
- **Parameter 2:** No Rujukan

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": { "jumlahSEP": "1" } }

### 3.10. SEP

Semua service: Format JSON, `Content-Type: Application/x-www-form-urlencoded` (kecuali disebut lain).

#### Pembuatan SEP

#### 3.10.1. Insert SEP (v1.1)

- **URL:** `{BASE URL}/{Service Name}/SEP/1.1/insert`  
- **Fungsi:** Insert SEP versi 1.1  
- **Method:** `POST`

**Request (contoh)**

{

  "request": {

    "t\_sep": {

      "noKartu": "0001112230666",

      "tglSep": "2017-10-18",

      "ppkPelayanan": "0301R001",

      "jnsPelayanan": "2",

      "klsRawat": "3",

      "noMR": "123456",

      "rujukan": {

        "asalRujukan": "1",

        "tglRujukan": "2017-10-17",

        "noRujukan": "1234567",

        "ppkRujukan": "00010001"

      },

      "catatan": "test",

      "diagAwal": "A00.1",

      "poli": { "tujuan": "INT", "eksekutif": "0" },

      "cob": { "cob": "0" },

      "katarak": { "katarak": "0" },

      "jaminan": {

        "lakaLantas": "0",

        "penjamin": {

          "penjamin": "1",

          "tglKejadian": "2018-08-06",

          "keterangan": "kll",

          "suplesi": {

            "suplesi": "0",

            "noSepSuplesi": "0301R0010718V000001",

            "lokasiLaka": { "kdPropinsi": "03", "kdKabupaten": "0050", "kdKecamatan": "0574" }

          }

        }

      },

      "skdp": { "noSurat": "000002", "kodeDPJP": "31661" },

      "noTelp": "081919999",

      "user": "Coba Ws"

    }

  }

}

**Request (keterangan field)**

"noKartu"        : {nokartu BPJS}

"tglSep"         : {tanggal penerbitan sep format yyyy-mm-dd}

"ppkPelayanan"   : {kode faskes pemberi pelayanan}

"jnsPelayanan"   : {1. r.inap 2\. r.jalan}

"klsRawat"       : {1. kelas 1, 2\. kelas 2, 3\. kelas 3}

"noMR"           : {nomor medical record RS}

"rujukan.asalRujukan" : {1.Faskes 1, 2\. Faskes 2 (RS)}

"rujukan.tglRujukan"  : {format yyyy-mm-dd}

"rujukan.noRujukan"   : {nomor rujukan}

"rujukan.ppkRujukan"  : {kode faskes rujukan \-\> referensi faskes}

"catatan"        : {catatan peserta}

"diagAwal"       : {diagnosa awal ICD10 \-\> referensi diagnosa}

"poli.tujuan"    : {kode poli \-\> referensi poli}

"poli.eksekutif" : {0. Tidak 1\. Ya}

"cob.cob"        : {0. Tidak 1\. Ya}

"katarak.katarak": {0. Tidak 1\. Ya}

"jaminan.lakaLantas" : {Kecelakaan Lalu Lintas \-\> 0\. Tidak 1\. Ya}

"jaminan.penjamin.penjamin" : {1=Jasa Raharja PT, 2=BPJS Ketenagakerjaan, 3=TASPEN PT, 4=ASABRI PT;

                               jika lebih dari 1 isi \-\> "1,2" (delimiter koma)}

"jaminan.penjamin.tglKejadian" : {tanggal kejadian KLL, yyyy-mm-dd}

"jaminan.penjamin.keterangan"  : {Keterangan Kejadian KLL}

"...suplesi.suplesi"      : {0. Tidak 1\. Ya}

"...suplesi.noSepSuplesi" : {No. SEP jika terdapat suplesi}

"...lokasiLaka"           : {kdPropinsi, kdKabupaten, kdKecamatan}

"skdp.noSurat"   : {Nomor Surat Kontrol}

"skdp.kodeDPJP"  : {kode dokter DPJP \-\> referensi dokter DPJP}

"noTelp"         : {nomor telepon}

"user"           : {user pembuat SEP}

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "sep": {

      "catatan": "test",

      "diagnosa": "A00.1 \- Cholera due to Vibrio cholerae 01, biovar eltor",

      "jnsPelayanan": "R.Inap",

      "kelasRawat": "1",

      "noSep": "0301R0011117V000008",

      "penjamin": "-",

      "peserta": {

        "asuransi": "-",

        "hakKelas": "Kelas 1",

        "jnsPeserta": "PNS PUSAT",

        "kelamin": "Laki-Laki",

        "nama": "ZIYADUL",

        "noKartu": "0001112230666",

        "noMr": "123456",

        "tglLahir": "2008-02-05"

      },

      "informasi:": { "Dinsos": null, "prolanisPRB": null, "noSKTM": null },

      "poli": "-",

      "poliEksekutif": "-",

      "tglSep": "2017-10-12"

    }

  }

}

#### 3.10.2. Update SEP (v1.1)

- **URL:** `{BASE URL}/{Service Name}/SEP/1.1/Update`  
- **Method:** `PUT`

**Request (contoh)**

{

  "request": {

    "t\_sep": {

      "noSep": "0301R0011117V000008",

      "klsRawat": "1",

      "noMR": "123456",

      "rujukan": {

        "asalRujukan": "1",

        "tglRujukan": "2017-10-23",

        "noRujukan": "1234567",

        "ppkRujukan": "00010001"

      },

      "catatan": "test",

      "diagAwal": "B00.1",

      "poli": { "eksekutif": "0" },

      "cob": { "cob": "0" },

      "katarak": { "katarak": "1" },

      "skdp": { "noSurat": "12313123", "kodeDPJP": "39508" },

      "jaminan": {

        "lakaLantas": "1",

        "penjamin": {

          "penjamin": "1",

          "tglKejadian": "2018-08-06",

          "keterangan": "kll",

          "suplesi": {

            "suplesi": "0",

            "noSepSuplesi": "0301R0010718V000001",

            "lokasiLaka": { "kdPropinsi": "03", "kdKabupaten": "0050", "kdKecamatan": "0574" }

          }

        }

      },

      "noTelp": "081919999",

      "user": "Coba Ws"

    }

  }

}

Keterangan field sama dengan Insert SEP 1.1; `penjamin`: 1\. Jasa Raharja, 2\. BPJS Ketenagakerjaan, 3\. TASPEN, 4\. ASABRI. `noSepSuplesi` diambil dari Potensi Suplesi Jasa Raharja.

**Response**

{ "metaData": { "code": "200", "message": "Sukses" }, "response": "0301R0011117V000008" }

#### 3.10.3. Hapus SEP

- **URL:** `{BASE URL}/{Service Name}/SEP/Delete`  
- **Fungsi:** Hapus Data SEP  
- **Method:** `DELETE`

**Request**

{ "request": { "t\_sep": { "noSep": "0301R0011017V000007", "user": "Coba Ws" } } }

{ "request": { "t\_sep": { "noSep": "{nomor SEP}", "user": "{user pengguna SEP}" } } }

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011017V000007" }

#### 3.10.4. Cari SEP

- **URL:** `{BASE URL}/{Service Name}/SEP/{parameter}`  
- **Fungsi:** Melihat data detail SEP Peserta  
- **Method:** `GET`  
- **Parameter:** Nomor SEP Peserta

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "assestmenPel": { "kode": "1", "nama": "Poli spesialis tidak tersedia pada hari sebelumnya" },

    "catatan": "testinsert RJ",

    "cob": "0",

    "diagnosa": "Insulin-dependent diabetes mellitus",

    "dpjp": { "kdDPJP": "31348", "nmDPJP": "CIiNatXXAXSkrIrPId,ManFs.SDDMe" },

    "eSEP": "False",

    "flagProcedure": { "kode": "0", "nama": "Prosedur tidak berkelanjutan" },

    "informasi": null,

    "jnsPelayanan": "Rawat Jalan",

    "katarak": "0",

    "kdPenunjang": { "kode": "0", "nama": "" },

    "kdStatusKecelakaan": "0",

    "kelasRawat": "Kelas 3",

    "klsRawat": {

      "klsRawatHak": "3", "klsRawatNaik": null,

      "pembiayaan": null, "penanggungJawab": null

    },

    "kontrol": { "kdDokter": null, "nmDokter": null, "noSurat": null },

    "lokasiKejadian": {

      "kdKab": null, "kdKec": null, "kdProp": null,

      "ketKejadian": null, "lokasi": null, "tglKejadian": null

    },

    "nmstatusKecelakaan": "Bukan Kecelakaan",

    "noRujukan": null,

    "noSep": "0301R0111125V000011",

    "penjamin": null,

    "peserta": {

      "asuransi": null, "hakKelas": "Kelas 3", "jnsPeserta": "MANDIRI",

      "kdStatusPRB": null, "kelamin": "P", "nama": "ARMSTIOFIALR",

      "noKartu": "0002482505324", "noMr": "MR0652",

      "potensiPRB": null, "statusPRB": null, "tglLahir": "1983-09-07"

    },

    "poli": "INSTALASI GAWAT DARURAT",

    "poliEksekutif": "0",

    "tglSep": "2025-11-25",

    "tujuanKunj": { "kode": "0", "nama": "Normal" }

  }

}

#### 3.10.5. Cari SEP Terakhir berdasarkan Nomor Rujukan

- **URL:** `{BASE URL}/{Service Name}/Rujukan/lastsep/norujukan/{parameter}`  
- **Fungsi:** Melihat data detail SEP terakhir peserta berdasarkan nomor rujukan  
- **Method:** `GET`  
- **Parameter:** Nomor Rujukan

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "noSep": "0301R0010323V000039",

    "tglSep": "2023-03-30",

    "jnsPelayanan": "Rawat Jalan",

    "kelasRawat": "Kelas 3",

    "diagnosa": "Respiratory tuberculosis, bacteriologically and histologically confirmed",

    "noRujukan": "0050B1070223P000004",

    "poli": "PENYAKIT DALAM",

    "poliEksekutif": "0",

    "catatan": "testinsert RJ",

    "penjamin": null,

    "kdStatusKecelakaan": "0",

    "nmstatusKecelakaan": "Bukan Kecelakaan",

    "lokasiKejadian": { "kdKab": null, "kdKec": null, "kdProp": null, "ketKejadian": null, "lokasi": null, "tglKejadian": null },

    "dpjp": { "kdDPJP": "34050", "nmDPJP": "tapS,XXXryoShR..PaBDd" },

    "peserta": {

      "asuransi": null, "hakKelas": "Kelas 3", "jnsPeserta": "PBI (APBN)",

      "kelamin": "P", "nama": "ARSTNUU", "noKartu": "0002802875185",

      "noMr": "MR5185", "tglLahir": "1944-02-24"

    },

    "klsRawat": { "klsRawatHak": "3", "klsRawatNaik": null, "pembiayaan": null, "penanggungJawab": null },

    "kontrol": { "kdDokter": "34050", "nmDokter": "tapS,XXXryoShR..PaBDd", "noSurat": "0301R0010323K000008" },

    "cob": "0",

    "katarak": "0",

    "tujuanKunj": { "kode": "2", "nama": "Konsul Dokter" },

    "flagProcedure": { "kode": "0", "nama": "Prosedur tidak berkelanjutan" },

    "kdPenunjang": { "kode": "0", "nama": "" },

    "assestmenPel": { "kode": "1", "nama": "Poli spesialis tidak tersedia pada hari sebelumnya" },

    "eSEP": "True"

  }

}

#### 3.10.6. Insert SEP 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/2.0/insert`  
- **Fungsi:** Insert SEP versi 2.0  
- **Method:** `POST`

**Request (contoh)**

{

  "request": {

    "t\_sep": {

      "noKartu": "0001105689835",

      "tglSep": "2021-07-30",

      "ppkPelayanan": "0301R011",

      "jnsPelayanan": "1",

      "klsRawat": {

        "klsRawatHak": "2",

        "klsRawatNaik": "1",

        "pembiayaan": "1",

        "penanggungJawab": "Pribadi"

      },

      "noMR": "MR9835",

      "rujukan": {

        "asalRujukan": "2",

        "tglRujukan": "2021-07-23",

        "noRujukan": "RJKMR9835001",

        "ppkRujukan": "0301R011"

      },

      "catatan": "testinsert RI",

      "diagAwal": "E10",

      "poli": { "tujuan": "", "eksekutif": "0" },

      "cob": { "cob": "0" },

      "katarak": { "katarak": "0" },

      "jaminan": {

        "lakaLantas": "0",

        "noLP": "12345",

        "penjamin": {

          "tglKejadian": "",

          "keterangan": "",

          "suplesi": {

            "suplesi": "0",

            "noSepSuplesi": "",

            "lokasiLaka": { "kdPropinsi": "", "kdKabupaten": "", "kdKecamatan": "" }

          }

        }

      },

      "tujuanKunj": "0",

      "flagProcedure": "",

      "kdPenunjang": "",

      "assesmentPel": "",

      "skdp": { "noSurat": "0301R0110721K000021", "kodeDPJP": "31574" },

      "dpjpLayan": "",

      "noTelp": "081111111101",

      "user": "Coba Ws"

    }

  }

}

**Keterangan field khusus SEP 2.0**

| Field | Keterangan |
| :---- | :---- |
| `klsRawat.klsRawatHak` | Sesuai kelas rawat peserta: 1\. Kelas 1, 2\. Kelas 2, 3\. Kelas 3 |
| `klsRawat.klsRawatNaik` | Diisi jika naik kelas rawat: 1\. VVIP, 2\. VIP, 3\. Kelas 1, 4\. Kelas 2, 5\. Kelas 3, 6\. ICCU, 7\. ICU, 8\. Diatas Kelas 1 |
| `klsRawat.pembiayaan` | 1\. Pribadi, 2\. Pemberi Kerja, 3\. Asuransi Kesehatan Tambahan (diisi jika naik kelas rawat) |
| `klsRawat.penanggungJawab` | Contoh: jika pembiayaan `1` maka `penanggungJawab = "Pribadi"` (diisi jika naik kelas rawat) |
| `jaminan.lakaLantas` | `0`: Bukan Kecelakaan Lalu Lintas \[BKLL\], `1`: KLL dan bukan Kecelakaan Kerja \[BKK\], `2`: KLL dan KK, `3`: KK |
| `jaminan.noLP` | No. LP |
| `tujuanKunj` | `0`: Normal, `1`: Prosedur, `2`: Konsul Dokter |
| `flagProcedure` | `0`: Prosedur Tidak Berkelanjutan, `1`: Prosedur dan Terapi Berkelanjutan → diisi `""` jika `tujuanKunj = "0"` |
| `kdPenunjang` | `1`: Radioterapi, `2`: Kemoterapi, `3`: Rehabilitasi Medik, `4`: Rehabilitasi Psikososial, `5`: Transfusi Darah, `6`: Pelayanan Gigi, `7`: Laboratorium, `8`: USG, `9`: Farmasi, `10`: Lain-Lain, `11`: MRI, `12`: HEMODIALISA → diisi `""` jika `tujuanKunj = "0"` |
| `assesmentPel` | `1`: Poli spesialis tidak tersedia pada hari sebelumnya, `2`: Jam Poli telah berakhir pada hari sebelumnya, `3`: Dokter Spesialis yang dimaksud tidak praktek pada hari sebelumnya, `4`: Atas Instruksi RS, `5`: Tujuan Kontrol → diisi jika `tujuanKunj = "2"` atau `"0"` (poli tujuan beda dengan poli rujukan dan hari beda) |
| `dpjpLayan` | Contoh `"000002"` — tidak diisi jika `jnsPelayanan = "1"` (RANAP) |

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "sep": {

      "assestmenPel": "1",

      "catatan": "testinsert RJ",

      "diagnosa": "A15 \- Respiratory tuberculosis, bacteriologically and histologically confirmed",

      "flagProcedure": "",

      "informasi": { "dinsos": null, "eSEP": "True", "noSKTM": null, "prolanisPRB": null },

      "jnsPelayanan": "R.Jalan",

      "kdPenunjang": "",

      "kdPoli": "INT",

      "kelasRawat": "-",

      "noRujukan": "0050B1070223P000004",

      "noSep": "0301R0010323V000039",

      "penjamin": "-",

      "peserta": {

        "asuransi": "-", "hakKelas": "Kelas 3", "jnsPeserta": "PBI (APBN)",

        "kelamin": "Perempuan", "nama": "ARSTNUU", "noKartu": "0002802875185",

        "noMr": "MR5185", "tglLahir": "1944-02-24"

      },

      "poli": "PENYAKIT DALAM",

      "poliEksekutif": "Tidak",

      "tglSep": "2023-03-30",

      "tujuanKunj": "2"

    }

  }

}

#### 3.10.7. Update SEP 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/2.0/update`  
- **Method:** `PUT`

**Request**

{

  "request": {

    "t\_sep": {

      "noSep": "0301R0110521V000037",

      "klsRawat": { "klsRawatHak": "3", "klsRawatNaik": "", "pembiayaan": "", "penanggungJawab": "" },

      "noMR": "00469120",

      "catatan": "",

      "diagAwal": "E10",

      "poli": { "tujuan": "IGD", "eksekutif": "0" },

      "cob": { "cob": "0" },

      "katarak": { "katarak": "0" },

      "jaminan": {

        "lakaLantas": "0",

        "penjamin": {

          "tglKejadian": "",

          "keterangan": "",

          "suplesi": {

            "suplesi": "0",

            "noSepSuplesi": "",

            "lokasiLaka": { "kdPropinsi": "", "kdKabupaten": "", "kdKecamatan": "" }

          }

        }

      },

      "dpjpLayan": "46",

      "noTelp": "08522038363",

      "user": "Cobaws"

    }

  }

}

**Response**

{ "metaData": { "code": "200", "message": "Sukses" }, "response": "1101R0070420V000017" }

#### 3.10.8. Delete SEP 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/2.0/delete`  
- **Method:** `DELETE`

**Request**

{ "request": { "t\_sep": { "noSep": "0301R0011017V000007", "user": "Coba Ws" } } }

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011017V000007" }

#### Potensi Suplesi Jasa Raharja

#### 3.10.9. Suplesi Jasa Raharja

- **URL:** `{Base URL}/{Service Name}/sep/JasaRaharja/Suplesi/{Parameter 1}/tglPelayanan/{Parameter 2}`  
- **Fungsi:** Pencarian data potensi SEP sebagai Suplesi Jasa Raharja  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** No. Kartu Peserta  
- **Parameter 2:** Tgl. Pelayanan/SEP (`yyyy-mm-dd`)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "jaminan": \[

      {

        "noRegister": "1234",

        "noSep": "0301R0110818V000008",

        "noSepAwal": "0301R0110818V000008",

        "noSuratJaminan": "-",

        "tglKejadian": "2018-08-06",

        "tglSep": "2018-08-08"

      },

      {

        "noRegister": "44222",

        "noSep": "0301R0110818V000018",

        "noSepAwal": "0301R0110818V000008",

        "noSuratJaminan": "-",

        "tglKejadian": "2018-08-06",

        "tglSep": "2018-08-08"

      }

    \]

  }

}

#### 3.10.10. Data Induk Kecelakaan *(New)*

- **URL:** `{Base URL}/{Service Name}/sep/KllInduk/List/{Parameter 1}`  
- **Fungsi:** Pencarian data SEP Induk Kecelakaan Lalu Lintas  
- **Method:** `GET`  
- **Content-Type:** `application/json; charset=utf-8`  
- **Parameter 1:** No. Kartu Peserta

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "list": \[

      {

        "noSEP": "0301R0110421V000439",

        "tglKejadian": "2021-04-16",

        "ppkPelSEP": "0301R011",

        "kdProp": "14",

        "kdKab": "0200",

        "kdKec": "6122",

        "ketKejadian": "kll",

        "noSEPSuplesi": "0301R0110421V000435, 0301R0110421V000436, 0301R0110421V000437, 0301R0110421V000438"

      },

      {

        "noSEP": "1111R0010421V001672",

        "tglKejadian": "2021-04-14",

        "ppkPelSEP": "1111R001",

        "kdProp": "10",

        "kdKab": "0115",

        "kdKec": "1192",

        "ketKejadian": "KLL",

        "noSEPSuplesi": null

      }

    \]

  }

}

#### Approval Penjaminan SEP

#### 3.10.11. Pengajuan SEP

- **URL:** `{BASE URL}/{Service Name}/Sep/pengajuanSEP`  
- **Fungsi:** Pengajuan SEP  
- **Method:** `POST`

**Request**

{

  "request": {

    "t\_sep": {

      "noKartu": "0001300759569",

      "tglSep": "2021-03-26",

      "jnsPelayanan": "1",

      "jnsPengajuan": "2",

      "keterangan": "Hari libur",

      "user": "Coba Ws"

    }

  }

}

"noKartu"      : {nomor kartu BPJS}

"tglSep"       : {tanggal penerbitan sep format yyyy-mm-dd}

"jnsPelayanan" : {1. R.Inap  2\. R.Jalan}

"jnsPengajuan" : {1. pengajuan backdate, 2\. pengajuan finger print}

"keterangan"   : {keterangan}

"user"         : {user pemakai}

**Response**

{ "metadata": { "code": "200", "message": "OK" }, "response": "0003814312013" }

#### 3.10.12. Approval Pengajuan SEP

- **URL:** `{BASE URL}/{Service Name}/Sep/aprovalSEP`  
- **Fungsi:** Approval Pengajuan SEP  
- **Method:** `POST`

**Request** — tanpa parameter `jnsPengajuan` maka default `jnsPengajuan="1"` (Approval SEP Backdate):

{

  "request": {

    "t\_sep": {

      "noKartu": "0003814312013",

      "tglSep": "2017-10-26",

      "jnsPelayanan": "1",

      "keterangan": "Hari libur",

      "user": "Coba Ws"

    }

  }

}

Jika parameter `jnsPengajuan` ada nilainya, maka approval sesuai `jnsPengajuan`:

{

  "request": {

    "t\_sep": {

      "noKartu": "0003814312013",

      "tglSep": "2017-10-26",

      "jnsPelayanan": "1",

      "jnsPengajuan": "1",

      "keterangan": "Hari libur",

      "user": "Coba Ws"

    }

  }

}

**Response**

{ "metadata": { "code": "200", "message": "OK" }, "response": "0003814312013" }

#### 3.10.13. List Data Persetujuan SEP *(New)*

- **URL:** `{BASE URL}/{Service Name}/Sep/persetujuanSEP/list/bulan/{Parameter 1}/tahun/{Parameter 2}`  
- **Fungsi:** Get List Data Persetujuan SEP  
- **Method:** `GET`  
- **Parameter 1:** Bulan (1–12)  
- **Parameter 2:** Tahun

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      {

        "noKartu": "0002039003212",

        "nama": "MARTA SENTANA",

        "tglsep": "2021-11-23",

        "jnspelayanan": "RJ",

        "persetujuan": "Pengajuan",

        "status": "Tgl.SEP Backdate"

      }

    \]

  }

}

#### Update Tgl Pulang SEP

#### 3.10.14. Update Tanggal Pulang

- **URL:** `{BASE URL}/{Service Name}/Sep/updtglplg`  
- **Fungsi:** Update tanggal pulang SEP  
- **Method:** `PUT`

**Request**

{

  "request": {

    "t\_sep": {

      "noSep": "0301R00105160000569",

      "tglPlg": "2016-06-12 09:00:00",

      "ppkPelayanan": "0301R001"

    }

  }

}

"noSep"        : {Nomor SEP}

"tglPlg"       : {Tanggal Pulang format yyyy-MM-dd hh:mm:ss}

"ppkPelayanan" : {PPK Pelayanan SEP}

**Response**

{ "metadata": { "code": "200", "message": "OK" }, "response": "0301R00105160000569" }

#### 3.10.15. Update Tanggal Pulang 2.0 *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/2.0/updtglplg`  
- **Fungsi:** Update tanggal pulang SEP 2.0  
- **Method:** `PUT`

**Request**

{

  "request": {

    "t\_sep": {

      "noSep": "0301R0110121V000829",

      "statusPulang": "4",

      "noSuratMeninggal": "325/K/KMT/X/2021",

      "tglMeninggal": "2021-02-10",

      "tglPulang": "2021-02-14",

      "noLPManual": "",

      "user": "coba"

    }

  }

}

"statusPulang"     : {1: Atas Persetujuan Dokter, 3: Atas Permintaan Sendiri, 4: Meninggal, 5: Lain-lain}

"noSuratMeninggal" : {diisi jika statusPulang 4, selain itu kosong}

"tglMeninggal"     : {diisi jika statusPulang 4, selain itu kosong. format yyyy-MM-dd}

"tglPulang"        : {format yyyy-MM-dd}

"noLPManual"       : {diisi jika SEP-nya adalah KLL}

"user"             : {user}

**Response**

{ "metaData": { "code": "200", "message": "Ok" }, "response": null }

#### 3.10.16. List Data Update Tanggal Pulang *(New)*

- **URL:** `{BASE URL}/{Service Name}/Sep/updtglplg/list/bulan/{Parameter 1}/tahun/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Get List Data Update Tanggal Pulang  
- **Method:** `GET`  
- **Parameter 1:** Bulan (1–12)  
- **Parameter 2:** Tahun  
- **Parameter 3:** Filter (apabila dikosongkan akan menampilkan semua data pada bulan dan tahun pilihan)

**Response**

{

  "metaData": { "code": "200", "message": "Sukses" },

  "response": {

    "list": \[

      {

        "noSep": "0138R0221221V000032",

        "noSepUpdating": "0112R0761221V000014",

        "jnsPelayanan": "1",

        "ppkTujuan": "0138R022",

        "noKartu": "0002047251712",

        "nama": "SURIP",

        "tglSep": "2021-12-13",

        "tglPulang": "2021-12-15",

        "status": "",

        "tglMeninggal": "",

        "noSurat": "",

        "keterangan": "3.1.Peserta NoKa 0002047251712 telah mendapat Pelayanan R.Inap pada tgl. 13/12/2021 dan belum dipulangkan di RS CITRA MEDIKA DEPOK Dgn No.SEP 0138R0221221V000032",

        "user": "AdminUtam"

      }

    \]

  }

}

#### Integrasi SEP dan INA-CBG

#### 3.10.17. Integrasi SEP dengan INA-CBG

- **URL:** `{BASE URL}/{Service Name}/sep/cbg/{parameter}`  
- **Fungsi:** Pencarian No. SEP untuk Aplikasi INA-CBG 4.1  
- **Method:** `GET`  
- **Format:** **XML**  
- **Parameter:** Nomor SEP

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "pesertasep": {

      "kelamin": "P",

      "klsRawat": "3",

      "nama": "ANNA MIKRAD BA.",

      "noKartuBpjs": "0000001112958",

      "noMr": "0",

      "noRujukan": "222",

      "tglLahir": "1960-01-26",

      "tglPelayanan": "2016-09-22",

      "tktPelayanan": "2"

    }

  }

}

#### SEP Internal

#### 3.10.18. Data SEP Internal *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/Internal/{parameter 1}`  
- **Fungsi:** Data SEP Internal  
- **Method:** `GET`  
- **Parameter:** Nomor SEP (19 digit)

**Response**

{

  "metaData": { "code": "200", "message": "OK" },

  "response": {

    "count": "3",

    "list": \[

      {

        "tujuanrujuk": "SAR",

        "nmtujuanrujuk": "SARAF",

        "nmpoliasal": "PENYAKIT DALAM",

        "tglrujukinternal": "2020-11-19",

        "nosep": "0905R0031020V000397",

        "nosepref": "0905R0031120V004160",

        "ppkpelsep": "0905R003",

        "nokapst": "0000038761391",

        "tglsep": "2020-10-02",

        "nosurat": "0905R0031120N000922",

        "flaginternal": "0",

        "kdpoliasal": "0000038761391",

        "kdpolituj": "SAR",

        "kdpenunjang": "0",

        "nmpenunjang": null,

        "diagppk": "I15",

        "kddokter": "24271",

        "nmdokter": "dr. Nurhayana Lubis, Sp.S",

        "flagprosedur": null,

        "opsikonsul": "1",

        "flagsep": "False",

        "fuser": "0905R003\_anhar",

        "fdate": "2020-11-19",

        "nmdiag": "Secondary hypertension"

      }

    \]

  }

}

#### 3.10.19. Hapus SEP Internal *(New)*

- **URL:** `{BASE URL}/{Service Name}/SEP/Internal/delete`  
- **Fungsi:** Hapus SEP Internal  
- **Method:** `DELETE`

**Request**

{

  "request": {

    "t\_sep": {

      "noSep": "0301R0110421V000385",

      "noSurat": "0301R0110421N000088",

      "tglRujukanInternal": "2021-04-11",

      "kdPoliTuj": "PAR",

      "user": "Coba Ws"

    }

  }

}

"noSep"              : {nosep}

"noSurat"            : {nosurat}

"tglRujukanInternal" : {format yyyy-MM-dd}

"kdPoliTuj"          : {kdPoli, 3 digit}

"user"               : {user}

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": "0301R0011017V000007" }

#### Finger Print

#### 3.10.20. Get Finger Print

- **URL:** `{BASE URL}/{Service Name}/SEP/FingerPrint/Peserta/{parameter1}/TglPelayanan/{parameter2}`  
- **Fungsi:** Pencarian data fingerprint  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kartu Peserta  
- **Parameter 2:** Tanggal Pelayanan

**Response — jika telah dilakukan validasi fingerprint**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "kode": "1",

    "status": "Peserta telah melakukan validasi finger print pada tanggal 2020-01-21"

  }

}

**Response — jika belum dilakukan validasi fingerprint**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "kode": "0",

    "status": "Peserta belum melakukan validasi finger print"

  }

}

#### 3.10.21. Get List Finger Print

- **URL:** `{BASE URL}/{Service Name}/SEP/FingerPrint/List/Peserta/TglPelayanan/{parameter}`  
- **Fungsi:** List Finger Print  
- **Method:** `GET`  
- **Parameter:** Tanggal Pelayanan

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "list": \[

      { "noKartu": "0001244842648", "noSEP": "0301R0110120V009210" },

      { "noKartu": "0001244856813", "noSEP": "0301R0110120V009041" },

      { "noKartu": "0001244957229", "noSEP": "0301R0110120V009213" }

    \]

  }

}

#### Random Question

#### 3.10.22. Get Random Question

- **URL:** `{BASE URL}/{Service Name}/SEP/FingerPrint/randomquestion/faskesterdaftar/nokapst/{parameter1}/tglsep/{parameter2}`  
- **Fungsi:** Menampilkan Random Question  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kartu Peserta  
- **Parameter 2:** Tanggal Pelayanan

**Response**

{

  "metaData": { "code": "200", "message": "Ok" },

  "response": {

    "faskes": \[

      { "kode": "0177B030", "nama": "Klinik Citra Madina" },

      { "kode": "21061801", "nama": "DAMAU" },

      { "kode": "01031201", "nama": "PEUKAN BADA" }

    \]

  }

}

#### 3.10.23. Post Random Answer

- **URL:** `{BASE URL}/{Service Name}/SEP/FingerPrint/randomanswer`  
- **Fungsi:** POST Random Answer  
- **Method:** `POST`

**Request**

{

  "request": {

    "t\_sep": {

      "noKartu": "0002340532179",

      "tglSep": "2023-03-06",

      "jenPel": "1",

      "ppkPelSep": "0301R001",

      "tglLahir": "",

      "ppkPst": "09030300",

      "user": "user"

    }

  }

}

**Response**

{ "metaData": { "code": "200", "message": "Sukses" }, "response": "False" }

> `response`: `True` jika jawaban benar, `False` jika jawaban salah.

## 4\. Antrean RS

### 4.1. Antrean RS — WS BPJS (Diakses oleh sistem RS)

Semua service memakai header standar BPJS:

x-cons-id   : {cons id akses}

x-timestamp : {timestamp akses}

x-signature : {signature akses}

user\_key    : {userkey akses}

> Beberapa response bertanda **"Perlu dilakukan dekripsi di sisi client"** — lihat [How to Decrypt](#32-how-to-decrypt).

#### 4.1.1. Referensi Poli

- **URL:** `{BASE URL}/{Service Name}/ref/poli`  
- **Fungsi:** Melihat referensi poli yang ada pada Aplikasi HFIS  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "metadata": { "code": 1, "message": "OK" },

  "response": {

    "list": \[

      { "nmpoli": "AKUPUNTUR MEDIK", "nmsubspesialis": "AKUPUNTUR MEDIK", "kdsubspesialis": "AKP", "kdpoli": "AKP" },

      { "nmpoli": "ANAK", "nmsubspesialis": "ANAK ALERGI IMUNOLOGI", "kdsubspesialis": "027", "kdpoli": "ANA" }

    \]

  }

}

#### 4.1.2. Referensi Dokter

- **URL:** `{BASE URL}/{Service Name}/ref/dokter`  
- **Fungsi:** Melihat referensi dokter yang ada pada Aplikasi HFIS  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "metadata": { "code": 1, "message": "OK" },

  "response": {

    "list": \[

      { "namadokter": "drg. Kusumawati Sukadi, Sp.BM", "kodedokter": 700 },

      { "namadokter": "Dr. Dr. Noer Rachma, Sp.KFR", "kodedokter": 854 }

    \]

  }

}

#### 4.1.3. Referensi Jadwal Dokter

- **URL:** `{BASE URL}/{Service Name}/jadwaldokter/kodepoli/{Parameter1}/tanggal/{Parameter2}`  
- **Fungsi:** Melihat referensi jadwal dokter yang ada pada Aplikasi HFIS  
- **Method:** `GET`  
- **Parameter 1:** kode poli BPJS (contoh `ANA`)  
- **Parameter 2:** tanggal (contoh `2021-08-07`)  
- **Respon:** perlu dekripsi di sisi client

{

  "response": {

    "list": \[

      {

        "kodesubspesialis": "ANA", "hari": 4, "kapasitaspasien": 54, "libur": 0,

        "namahari": "KAMIS", "jadwal": "08:00 \- 12:00", "namasubspesialis": "ANAK",

        "namadokter": "DR. OKTORA WAHYU WIJAYANTO, SP.A",

        "kodepoli": "ANA", "namapoli": "Anak", "kodedokter": 33690

      },

      {

        "kodesubspesialis": "ANA", "hari": 4, "kapasitaspasien": 20, "libur": 0,

        "namahari": "KAMIS", "jadwal": "13:00 \- 17:00", "namasubspesialis": "ANAK",

        "namadokter": "DR. OKTORA WAHYU WIJAYANTO, SP.A",

        "kodepoli": "ANA", "namapoli": "Anak", "kodedokter": 33690

      }

    \]

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** `hari` \= 1 (Senin), 2 (Selasa), 3 (Rabu), 4 (Kamis), 5 (Jumat), 6 (Sabtu), 7 (Minggu), 8 (hari libur nasional).

#### 4.1.4. Referensi Poli Finger Print *(New)*

- **URL:** `{BASE URL}/{Service Name}/ref/poli/fp`  
- **Fungsi:** Melihat referensi poli finger print  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "response": {

    "list": \[

      { "kodesubspesialis": "027", "namasubspesialis": "Anak Alergi Imunologi", "kodepoli": "ANA", "namapoli": "ANAK" }

    \]

  },

  "metadata": { "message": "Ok", "code": 1 }

}

#### 4.1.5. Referensi Pasien Finger Print *(New)*

- **URL:** `{BASE URL}/{Service Name}/ref/pasien/fp/identitas/{nik/noka}/noidentitas/{noidentitas}`  
- **Fungsi:** Melihat referensi pasien finger print  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "response": {

    "nomorkartu": "0000000000031",

    "nik": "6748373747440003",

    "tgllahir": "2000-04-02",

    "daftarfp": 1

  },

  "metadata": { "message": "Ok", "code": 1 }

}

#### 4.1.6. Update Jadwal Dokter

- **URL:** `{BASE URL}/{Service Name}/jadwaldokter/updatejadwaldokter`  
- **Fungsi:** Update jadwal dokter yang ada pada Aplikasi HFIS  
- **Method:** `POST`

**Request**

{

  "kodepoli": "ANA",

  "kodesubspesialis": "ANA",

  "kodedokter": 12346,

  "jadwal": \[

    { "hari": "1", "buka": "08:00", "tutup": "10:00" },

    { "hari": "2", "buka": "15:00", "tutup": "17:00" }

  \]

}

"kodepoli"         : {kode poli BPJS}

"kodesubspesialis" : {kode subspesialis BPJS}

"kodedokter"       : {kode dokter BPJS}

"jadwal\[\].hari"    : {1 (senin) ... 7 (minggu), 8 (hari libur nasional)}

"jadwal\[\].buka"    : {waktu}

"jadwal\[\].tutup"   : {waktu}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

**Catatan:** Data yang berhasil disimpan menunggu approval dari BPJS atau otomatis approve jadwal dokter oleh sistem. Misal pengajuan perubahan jadwal oleh RS antara jam 00.00–20.00, kemudian alokasi approve manual oleh BPJS/cabang di jam 20.01–00.00. Jika pukul 00.00 belum dilakukan approval oleh kantor cabang, maka otomatis approve by sistem akan dilaksanakan setelah jam 00.00 dan perubahannya berlaku esok harinya (H+1).

#### 4.1.7. Tambah Antrean

- **URL:** `{BASE URL}/{Service Name}/antrean/add`  
- **Fungsi:** Menambah Antrean RS  
- **Method:** `POST`

**Request**

{

  "kodebooking": "16032021A001",

  "jenispasien": "JKN",

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "nohp": "085635228888",

  "kodepoli": "ANA",

  "namapoli": "Anak",

  "pasienbaru": 0,

  "norm": "123345",

  "tanggalperiksa": "2021-01-28",

  "kodedokter": 12345,

  "namadokter": "Dr. Hendra",

  "jampraktek": "08:00-16:00",

  "jeniskunjungan": 1,

  "nomorreferensi": "0001R0040116A000001",

  "nomorantrean": "A-12",

  "angkaantrean": 12,

  "estimasidilayani": 1615869169000,

  "sisakuotajkn": 5,

  "kuotajkn": 30,

  "sisakuotanonjkn": 5,

  "kuotanonjkn": 30,

  "keterangan": "Peserta harap 30 menit lebih awal guna pencatatan administrasi."

}

"kodebooking"      : {kodebooking yang dibuat unik}

"jenispasien"      : {JKN / NON JKN}

"nomorkartu"       : {noka pasien BPJS, diisi kosong jika NON JKN}

"nik"              : {nik pasien}

"nohp"             : {no hp pasien}

"kodepoli"         : {memakai kode subspesialis BPJS}

"namapoli"         : {nama poli}

"pasienbaru"       : {1 (Ya), 0 (Tidak)}

"norm"             : {no rekam medis pasien}

"tanggalperiksa"   : {tanggal periksa}

"kodedokter"       : {kode dokter BPJS}

"namadokter"       : {nama dokter}

"jampraktek"       : {jam praktek dokter}

"jeniskunjungan"   : {1 (Rujukan FKTP), 2 (Rujukan Internal), 3 (Kontrol), 4 (Rujukan Antar RS)}

"nomorreferensi"   : {norujukan/kontrol pasien JKN, diisi kosong jika NON JKN}

"nomorantrean"     : {nomor antrean pasien}

"angkaantrean"     : {angka antrean}

"estimasidilayani" : {waktu estimasi dilayani dalam miliseconds}

"sisakuotajkn"     : {sisa kuota JKN}

"kuotajkn"         : {kuota JKN}

"sisakuotanonjkn"  : {sisa kuota non JKN}

"kuotanonjkn"      : {kuota non JKN}

"keterangan"       : {informasi untuk pasien}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

#### 4.1.8. Tambah Antrean Farmasi *(New)*

- **URL:** `{BASE URL}/{Service Name}/antrean/farmasi/add`  
- **Fungsi:** Menambah Antrean Farmasi RS  
- **Method:** `POST`

**Request**

{

  "kodebooking": "16032021A001",

  "jenisresep": "racikan",

  "nomorantrean": 1,

  "keterangan": ""

}

> `jenisresep`: `racikan` / `non racikan`

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

#### 4.1.9. Update Waktu Antrean *(Update)*

- **URL:** `{BASE URL}/{Service Name}/antrean/updatewaktu`  
- **Fungsi:** Mengirimkan waktu tunggu / waktu layan  
- **Method:** `POST`

**Request**

{

  "kodebooking": "16032021A001",

  "taskid": 1,

  "waktu": 1616559330000,

  "jenisresep": "Tidak ada/Racikan/Non racikan"

}

**Nilai `taskid`**

| taskid | Keterangan |
| :---- | :---- |
| 1 | Mulai waktu tunggu admisi |
| 2 | Akhir waktu tunggu admisi / mulai waktu layan admisi |
| 3 | Akhir waktu layan admisi / mulai waktu tunggu poli |
| 4 | Akhir waktu tunggu poli / mulai waktu layan poli |
| 5 | Akhir waktu layan poli / mulai waktu tunggu farmasi |
| 6 | Akhir waktu tunggu farmasi / mulai waktu layan farmasi membuat obat |
| 7 | Akhir waktu obat selesai dibuat |
| 99 | Tidak hadir / batal |

`waktu` \= waktu dalam timestamp milisecond.

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

**Catatan:**

- Alur Task Id Pasien Baru: 1-2-3-4-5 (apabila ada obat tambah 6-7)  
- Alur Task Id Pasien Lama: 3-4-5 (apabila ada obat tambah 6-7)  
- Sisa antrean berkurang pada task 5  
- Pemanggilan antrean poli pasien muncul pada task 4  
- Check-in / mulai waktu tunggu untuk pasien baru mulai pada task 1  
- Check-in / mulai waktu tunggu untuk pasien lama mulai pada task 3  
- Agar terdapat validasi pada sistem RS supaya alur pengiriman Task Id berurutan dari awal, dan waktu Task Id yang kecil lebih dulu daripada Task Id yang besar (misal Task Id 1 \= 08.00, Task Id 2 \= 08.05)  
- `jenisresep`: Tidak ada / Racikan / Non racikan — khusus untuk RS yang sudah implementasi antrean farmasi. Jika belum/tidak, kolom `jenisresep` dapat dihilangkan.

#### 4.1.10. Batal Antrean

- **URL:** `{BASE URL}/{Service Name}/antrean/batal`  
- **Fungsi:** Membatalkan antrean pasien  
- **Method:** `POST`

**Request**

{

  "kodebooking": "16032021A001",

  "keterangan": "Terjadi perubahan jadwal dokter, silahkan daftar kembali"

}

"kodebooking" : {kodebooking yang didapat dari servis tambah antrean}

"keterangan"  : {alasan pembatalan}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

#### 4.1.11. List Waktu Task Id

- **URL:** `{BASE URL}/{Service Name}/antrean/getlisttask`  
- **Fungsi:** Melihat waktu task id yang telah dikirim ke BPJS  
- **Method:** `POST`

**Request**

{ "kodebooking": "Y03-20\#1617068533" }

**Response** (perlu dekripsi di sisi client)

{

  "response": {

    "list": \[

      {

        "wakturs": "16-03-2021 11:32:49 WIB",

        "waktu": "24-03-2021 12:55:23 WIB",

        "taskname": "mulai waktu tunggu admisi",

        "taskid": 1,

        "kodebooking": "Y03-20\#1617068533"

      }

    \]

  },

  "metadata": { "code": 200, "message": "OK" }

}

#### 4.1.12. Dashboard Per Tanggal

- **URL:** `{Base URL}/{Service Name}/dashboard/waktutunggu/tanggal/{Parameter1}/waktu/{Parameter2}`  
- **Fungsi:** Dashboard waktu per tanggal  
- **Method:** `GET`  
- **Parameter 1:** tanggal (contoh `2021-04-16`)  
- **Parameter 2:** waktu → `rs` atau `server`

{

  "metadata": { "code": 200, "message": "OK" },

  "response": {

    "list": \[

      {

        "kdppk": "1311R002",

        "waktu\_task1": 0, "waktu\_task2": 0, "waktu\_task3": 0,

        "waktu\_task4": 0, "waktu\_task5": 0, "waktu\_task6": 0,

        "avg\_waktu\_task1": 0, "avg\_waktu\_task2": 0, "avg\_waktu\_task3": 0,

        "avg\_waktu\_task4": 0, "avg\_waktu\_task5": 0, "avg\_waktu\_task6": 0,

        "jumlah\_antrean": 1,

        "namapoli": "BEDAH",

        "nmppk": "RSU AISYIYAH",

        "kodepoli": "BED",

        "insertdate": 1627873951000,

        "tanggal": "2021-04-16"

      }

    \]

  }

}

**Catatan:**

a) Waktu Task 1 \= Waktu tunggu admisi (detik) b) Waktu Task 2 \= Waktu layan admisi (detik) c) Waktu Task 3 \= Waktu tunggu poli (detik) d) Waktu Task 4 \= Waktu layan poli (detik) e) Waktu Task 5 \= Waktu tunggu farmasi (detik) f) Waktu Task 6 \= Waktu layan farmasi (detik) g) `insertdate` \= waktu pengambilan data, timestamp dalam milisecond h) Waktu **server** adalah data waktu (task 1-6) yang dicatat oleh server BPJS Kesehatan setelah RS mengirimkan data, sedangkan waktu **rs** adalah data waktu (task 1-6) yang dikirimkan oleh RS.

#### 4.1.13. Dashboard Per Bulan

- **URL:** `{Base URL}/{Service Name}/dashboard/waktutunggu/bulan/{Parameter1}/tahun/{Parameter2}/waktu/{Parameter3}`  
- **Fungsi:** Dashboard waktu per bulan  
- **Method:** `GET`  
- **Parameter 1:** bulan (contoh `07`)  
- **Parameter 2:** tahun (contoh `2021`)  
- **Parameter 3:** waktu → `rs` atau `server`  
- **Response & catatan:** sama dengan 5.1.12.

#### 4.1.14–4.1.17. Data Pendaftaran Antrean *(New)*

Keempat service berikut `GET`, JSON, header standar, dan **response perlu dekripsi di sisi client** dengan struktur yang sama.

| Service | URL |
| :---- | :---- |
| Antrean Per Tanggal | `{BASE URL}/{Service Name}/antrean/pendaftaran/tanggal/{tanggal}` |
| Antrean Per Kode Booking | `{BASE URL}/{Service Name}/antrean/pendaftaran/kodebooking/{kodebooking}` |
| Antrean Belum Dilayani | `{BASE URL}/{Service Name}/antrean/pendaftaran/aktif` |
| Antrean Belum Dilayani Per Poli/Dokter/Hari/Jam Praktek | `{BASE URL}/{Service Name}/antrean/pendaftaran/kodepoli/{kodepoli}/kodedokter/{kodedokter}/hari/{hari}/jampraktek/{jampraktek}` |

**Response**

{

  "response": {

    "list": \[

      {

        "kodebooking": "ABC0000001",

        "tanggal": "2021-03-24",

        "kodepoli": "INT",

        "kodedokter": 1234,

        "jampraktek": "08:00-17:00",

        "nik": "2749494383830001",

        "nokapst": "0000000000013",

        "nohp": "081234567890",

        "norekammedis": "654321",

        "jeniskunjungan": 1,

        "nomorreferensi": "1029R0021221K000012",

        "sumberdata": "Mobile JKN",

        "ispeserta": 1,

        "noantrean": "INT-0001",

        "estimasidilayani": 1669278161000,

        "createdtime": 1669278161000,

        "status": "Selesai dilayani"

      }

    \]

  },

  "metadata": { "code": 200, "message": "OK" }

}

### 4.2. Antrean RS — WS RS (Web Service yang dibuat RS, diakses Mobile JKN)

> **URL:** RS mengirimkan URL masing-masing WS yang sudah dibuat untuk diakses oleh sistem BPJS **Format:** JSON

#### 4.2.1. Token

- **Fungsi:** Membuat token  
- **Method:** `GET`  
- **Header:** `x-username: {user akses}` , `x-password: {password akses}`

**Response**

{

  "response": { "token": "1231242353534645645" },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** User dan password yang diberikan ke BPJS Kesehatan untuk mengakses WS yang dibuat oleh RS.

#### 4.2.2. Status Antrean

- **Fungsi:** Menampilkan status antrean per poli (digunakan untuk perencanaan kedatangan pasien)  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "kodepoli": "ANA",

  "kodedokter": 12346,

  "tanggalperiksa": "2020-01-28",

  "jampraktek": "08:00-16:00"

}

{

  "kodepoli": "{memakai kode subspesialis BPJS}",

  "kodedokter": {kode dokter BPJS},

  "tanggalperiksa": "{tanggal rencana berobat}",

  "jampraktek": "{waktu praktek dokter yang diambil dari Aplikasi HFIS}"

}

**Response**

{

  "response": {

    "namapoli": "Anak",

    "namadokter": "Dr. Hendra",

    "totalantrean": 25,

    "sisaantrean": 4,

    "antreanpanggil": "A-21",

    "sisakuotajkn": 5,

    "kuotajkn": 30,

    "sisakuotanonjkn": 5,

    "kuotanonjkn": 30,

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.3. Ambil Antrean

- **Fungsi:** Mengambil antrean  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "nohp": "085635228888",

  "kodepoli": "ANA",

  "norm": "123345",

  "tanggalperiksa": "2021-01-28",

  "kodedokter": 12345,

  "jampraktek": "08:00-16:00",

  "jeniskunjungan": 1,

  "nomorreferensi": "0001R0040116A000001"

}

{

  "nomorkartu": "{noka pasien BPJS, diisi kosong jika NON JKN}",

  "nik": "{nik pasien}",

  "nohp": "{no hp pasien}",

  "kodepoli": "{memakai kode subspesialis BPJS}",

  "norm": "{no rekam medis pasien}",

  "tanggalperiksa": "{tanggal periksa}",

  "kodedokter": {kode dokter BPJS},

  "jampraktek": "{jam praktek dokter}",

  "jeniskunjungan": {1 (Rujukan FKTP), 2 (Rujukan Internal), 3 (Kontrol), 4 (Rujukan Antar RS)},

  "nomorreferensi": "{norujukan/kontrol pasien JKN, diisi kosong jika NON JKN}"

}

**Response**

{

  "response": {

    "nomorantrean": "A-12",

    "angkaantrean": 12,

    "kodebooking": "16032021A001",

    "norm": "123345",

    "namapoli": "Anak",

    "namadokter": "Dr. Hendra",

    "estimasidilayani": 1615869169000,

    "sisakuotajkn": 5,

    "kuotajkn": 30,

    "sisakuotanonjkn": 5,

    "kuotanonjkn": 30,

    "keterangan": "Peserta harap 60 menit lebih awal guna pencatatan administrasi."

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:**

- `estimasidilayani` : format dalam milisecond  
- Metadata code — `200`: Sukses, `201`: Gagal, `202`: Pasien Baru  
- Ketika RS merespon code `202`, Mobile JKN akan mengirimkan data pasien baru (hit WS Info Pasien Baru).

#### 4.2.4. Sisa Antrean

- **Fungsi:** Melihat sisa antrean di hari H pelayanan  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{ "kodebooking": "{kodebooking yang unik yang diambil dari WS Ambil Antrean}" }

{ "kodebooking": "16032021A001" }

**Response**

{

  "response": {

    "nomorantrean": "A20",

    "namapoli": "Anak",

    "namadokter": "Dr. Hendra",

    "sisaantrean": 12,

    "antreanpanggil": "A-8",

    "waktutunggu": 9000,

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:**

- Format waktu dalam detik dengan formula: `SPM * (sisa antrean - 1)`  
- Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.5. Batal Antrean

- **URL:** `{BASE URL}/antrean/batal`  
- **Fungsi:** Membatalkan antrean pasien  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "kodebooking": "16032021A001",

  "keterangan": "Ada kebutuhan mendadak"

}

{

  "kodebooking": "{kodebooking yang didapat dari WS Ambil Antrean}",

  "keterangan": "{alasan pembatalan}"

}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

**Catatan:**

- Format waktu dalam detik dengan formula: `SPM * (sisa antrean - 1)`  
- Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.6. Check In

- **Fungsi:** Memastikan pasien sudah datang di RS  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "kodebooking": "16032021A001",

  "waktu": 1616559330000

}

{

  "kodebooking": "{kodebooking yang didapat dari WS Ambil Antrean}",

  "waktu": {waktu pasien checkin format timestamp dalam milisecond}

}

**Response**

"metadata": { "code": 200, "message": "OK" }

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.7. Info Pasien Baru

- **Fungsi:** Informasi identitas pasien baru yang belum punya rekam medis (tidak ada norm di Aplikasi VClaim)  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "nomorkk": "3212345678987654",

  "nama": "sumarsono",

  "jeniskelamin": "L",

  "tanggallahir": "1985-03-01",

  "nohp": "085635228888",

  "alamat": "alamat yang muncul merupakan alamat lengkap",

  "kodeprop": "11",

  "namaprop": "Jawa Barat",

  "kodedati2": "0120",

  "namadati2": "Kab. Bandung",

  "kodekec": "1319",

  "namakec": "Soreang",

  "kodekel": "D2105",

  "namakel": "Cingcin",

  "rw": "001",

  "rt": "013"

}

{

  "nomorkartu": "{no kartu pasien JKN}",

  "nik": "{nik pasien}",

  "nomorkk": "{no kk pasien}",

  "nama": "{nama pasien}",

  "jeniskelamin": "{jenis kelamin pasien}",

  "tanggallahir": "{tanggal lahir pasien}",

  "nohp": "{no hp pasien}",

  "alamat": "{alamat pasien}",

  "kodeprop": "{kode propinsi BPJS}",

  "namaprop": "{nama propinsi}",

  "kodedati2": "{kode kota/kab BPJS}",

  "namadati2": "{nama kota/kab}",

  "kodekec": "{kode kecamatan BPJS}",

  "namakec": "{nama kecamatan}",

  "kodekel": "{kode kelurahan BPJS}",

  "namakel": "{nama kelurahan}",

  "rw": "{no RT}",

  "rt": "{no RW}"

}

**Response**

{

  "response": { "norm": "123456" },

  "metadata": {

    "message": "Harap datang ke admisi untuk melengkapi data rekam medis",

    "code": 200

  }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.8. Jadwal Operasi RS

- **Fungsi:** Informasi jadwal operasi di rumah sakit  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{

  "tanggalawal": "2019-12-11",

  "tanggalakhir": "2019-12-13"

}

{

  "tanggalawal": "{tanggal awal pencarian}",

  "tanggalakhir": "{tanggal akhir pencarian}"

}

**Response**

{

  "response": {

    "list": \[

      {

        "kodebooking": "123456ZXC",

        "tanggaloperasi": "2019-12-11",

        "jenistindakan": "operasi gigi",

        "kodepoli": "001",

        "namapoli": "Poli Bedah Mulut",

        "terlaksana": 1,

        "nopeserta": "0000000924782",

        "lastupdate": 1577417743000

      },

      {

        "kodebooking": "67890QWE",

        "tanggaloperasi": "2019-12-11",

        "jenistindakan": "operasi mulut",

        "kodepoli": "001",

        "namapoli": "Poli Bedah Mulut",

        "terlaksana": 0,

        "nopeserta": "",

        "lastupdate": 1577417743000

      }

    \]

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:**

- Kode poli memakai kode subspesialis BPJS  
- Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.9. Jadwal Operasi Pasien

- **Fungsi:** Informasi jadwal operasi per pasien  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{ "nopeserta": "0000000000123" }

{ "nopeserta": "{no kartu pasien JKN}" }

**Response**

{

  "response": {

    "list": \[

      {

        "kodebooking": "123456ZXC",

        "tanggaloperasi": "2019-12-11",

        "jenistindakan": "operasi gigi",

        "kodepoli": "001",

        "namapoli": "Poli Bedah Mulut",

        "terlaksana": 0

      }

    \]

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:**

- Kode poli memakai kode subspesialis BPJS  
- Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 4.2.10. Ambil Antrean Farmasi *(New)*

- **Fungsi:** Mengambil antrean farmasi  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{ "kodebooking": "00012345678" }

**Response**

{

  "response": {

    "jenisresep": "Racikan/Non Racikan",

    "nomorantrean": 1,

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

#### 4.2.11. Status Antrean Farmasi *(New)*

- **Fungsi:** Mengetahui status antrean farmasi  
- **Method:** `POST`  
- **Header:** `x-token: {token}` , `x-username: {user akses}`

**Request**

{ "kodebooking": "00012345678" }

**Response**

{

  "response": {

    "jenisresep": "Racikan/Non Racikan",

    "totalantrean": 10,

    "sisaantrean": 8,

    "antreanpanggil": 2,

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

## 5\. Apotek

Semua service Apotek: Format JSON, `Content-Type: application/json; charset=utf-8` (kecuali disebut lain).

### 5.1. Referensi

#### 5.1.1. DPHO

- **URL:** `{Base URL}/{Service Name}/referensi/dpho`  
- **Fungsi:** Daftar Obat DPHO  
- **Method:** `GET`

{

  "response": {

    "list": \[

      {

        "kodeobat": "11250805294",

        "namaobat": "Levotiroksin 150 SK tab 150 mcg",

        "prb": "False", "kronis": "True", "kemo": "False",

        "harga": "1550", "restriksi": "Null",

        "generik": "Levotiroksin", "aktif": null,

        "sedia": "150", "stok": "100"

      },

      {

        "kodeobat": "11250805295",

        "namaobat": "Okskarbazepin 300 SK tab 300 mg",

        "prb": "True", "kronis": "True", "kemo": "False",

        "harga": "5028", "restriksi": "Null",

        "generik": "Okskarbazepin", "aktif": null,

        "sedia": "300", "stok": null

      }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

#### 5.1.2. Poli

- **URL:** `{Base URL}/{Service Name}/referensi/poli/{Parameter}`  
- **Fungsi:** Daftar Poli  
- **Method:** `GET`  
- **Parameter:** Kode atau Nama Poli

{

  "response": {

    "poli": \[

      { "kode": "ICU", "nama": "Intensive Care Unit" },

      { "kode": "INT", "nama": "Poli Penyakit Dalam" },

      { "kode": "IVP", "nama": "Intravena Pydografi" }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

#### 5.1.3. Fasilitas Kesehatan

- **URL:** `{Base URL}/{Service Name}/referensi/ppk/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Pencarian data fasilitas kesehatan  
- **Method:** `GET`  
- **Parameter 1:** Jenis Faskes (1. Faskes 1, 2\. Faskes 2/RS)  
- **Parameter 2:** nama faskes

{

  "response": {

    "faskes": \[

      { "kode": "00161001", "nama": "PUSKESMAS SANGIRAN \- KAB. SIMEULUE" },

      { "kode": "00161002", "nama": "PUSKESMAS SIMEULUE \- KAB. SIMEULUE" }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

#### 5.1.4. Setting Apotek

- **URL:** `{Base URL}/{Service Name}/referensi/settingppk/read/{Parameter}`  
- **Fungsi:** Pencarian Setting Apotek  
- **Method:** `GET`  
- **Parameter:** Kode Apotek

{

  "response": {

    "kode": "0112A017",

    "namaapoteker": "masapo",

    "namakepala": "maskep",

    "jabatankepala": "Kepala Apotek",

    "nipkepala": "34567",

    "siup": "1112233",

    "alamat": "Jl. Kebayoran Lama No. 34 K",

    "kota": "jakarta selatan",

    "namaverifikator": "masver",

    "nppverifikator": "12345",

    "namapetugasapotek": "maspet",

    "nippetugasapotek": "23456",

    "checkstock": "False"

  },

  "metaData": { "code": "200", "message": "OK" }

}

#### 5.1.5. Spesialistik

- **URL:** `{Base URL}/{Service Name}/referensi/spesialistik`  
- **Fungsi:** Pencarian data spesialistik  
- **Method:** `GET`

{

  "response": {

    "list": \[

      { "kode": "11", "nama": "Spesialis Anestesiologi dan Reanimasi" },

      { "kode": "27", "nama": "Spesialis Forensik" },

      { "kode": "28", "nama": "Spesialis Onkologi" }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

#### 5.1.6. Obat

- **URL:** `{Base URL}/{Service Name}/referensi/obat/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Pencarian obat  
- **Method:** `GET`  
- **Parameter 1:** Kode Jenis Obat  
- **Parameter 2:** Tgl Resep  
- **Parameter 3:** Filter Pencarian

{

  "response": {

    "list": \[

      { "kode": "13210404174", "nama": "Amlodipin 5 Temp tab 5 mg", "harga": "75" },

      { "kode": "13210404294", "nama": "Amlodipin 10 Temp tab 10 mg", "harga": "99" }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

### 5.2. Obat — Penyimpanan Obat

#### 5.2.1. Non Racikan

- **URL:** `{Base URL}/{Service Name}/obatnonracikan/v3/insert`  
- **Fungsi:** Simpan Obat Non Racikan  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "NOSJP": "0112A01704190000001",

  "NORESEP": "01236",

  "KDOBT": "123456",

  "NMOBAT": "IVAN",

  "SIGNA1OBT": 1,

  "SIGNA2OBT": 1,

  "JMLOBT": 1,

  "JHO": 1,

  "CatKhsObt": "TES"

}

**Response**

{ "response": null, "metaData": { "code": 200, "message": "Ok" } }

#### 5.2.2. Racikan

- **URL:** `{Base URL}/{Service Name}/obatracikan/v3/insert`  
- **Fungsi:** Simpan Obat Racikan  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "NOSJP": "0112A01704190000001",

  "NORESEP": "01236",

  "JNSROBT": "R.01",

  "KDOBT": "012131",

  "NMOBAT": "OBAT SOA 1",

  "SIGNA1OBT": 1,

  "SIGNA2OBT": 1,

  "PERMINTAAN": 1,

  "JMLOBT": 1,

  "JHO": 1,

  "CatKhsObt": "RACIKAN 1"

}

**Response**

{ "response": null, "metaData": { "code": 200, "message": "Ok" } }

#### 5.2.3. Update Stok Obat *(New)*

- **URL:** `{Base URL}/{Service Name}/UpdateStokObat/updatestok`  
- **Fungsi:** Menerima data stok obat dari sistem informasi apotek ke aplikasi Apotek Online  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{ "KDOBAT": "11250805294", "STOK": 100 }

**Response**

{

  "response": null,

  "metaData": { "code": "200", "message": "Stok obat berhasil diperbarui" }

}

### 5.3. Pelayanan Obat

#### 5.3.1. Hapus Pelayanan Obat

- **URL:** `{Base URL}/{Service Name}/pelayanan/obat/hapus/`  
- **Fungsi:** Hapus Pelayanan Obat  
- **Method:** `DELETE`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "nosepapotek": "1801A00104190000001",

  "noresep": "12345",

  "kodeobat": "25180404057",

  "tipeobat": "N"

}

**Response**

{

  "response": "Data berhasil dihapus.",

  "metaData": { "code": "200", "message": "Ok" }

}

#### 5.3.2. Daftar Pelayanan Obat

- **URL:** `{Base URL}/{Service Name}/obat/daftar/{Parameter 1}`  
- **Fungsi:** Daftar Pelayanan Obat  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan/SEP

**Response**

{

  "response": {

    "detailsep": {

      "noSepApotek": "1801A00104190000001",

      "noSepAsal": "1801R0010419V000001",

      "noresep": "12345",

      "nokartu": "0000000000044",

      "nmpst": "AGUSMA",

      "kdjnsobat": "1",

      "nmjnsobat": "Obat PRB",

      "tglpelayanan": "2019-04-04",

      "listobat": {

        "kodeobat": "25180404057",

        "namaobat": "Amlodipin 10 Plab tab 10 mg",

        "tipeobat": "N",

        "signa1": "1.00",

        "signa2": "1.00",

        "hari": "23.00",

        "permintaan": null,

        "jumlah": "23.00",

        "harga": "2797"

      }

    },

    "metaData": { "code": "200", "message": "Ok" }

  }

}

#### 5.3.3. Riwayat Pelayanan Obat

- **URL:** `{Base URL}/{Service Name}/riwayatobat/{parameter 1}/{parameter 2}/{parameter 3}`  
- **Fungsi:** Riwayat Pelayanan Obat  
- **Method:** `GET`  
- **Parameter 1:** Tgl Awal  
- **Parameter 2:** Tgl Akhir  
- **Parameter 3:** No Kartu

**Response**

{

  "response": {

    "list": {

      "nokartu": "0000000000044",

      "namapeserta": "AGUSMA",

      "tgllhr": "1973-11-03",

      "history": \[

        {

          "nosjp": "1101A00309180000002",

          "tglpelayanan": "2018-09-13",

          "noresep": "00001",

          "kodeobat": "12180400002",

          "namaobat": "Akarbose 50 Dexa tab 50 mg",

          "jmlobat": "46.00"

        },

        {

          "nosjp": "1101A00309180000003",

          "tglpelayanan": "2018-09-16",

          "noresep": "00002",

          "kodeobat": "12180401313",

          "namaobat": "Triheksilfenidil 2 Mers tab 2 mg",

          "jmlobat": "60.00"

        }

      \]

    }

  },

  "metaData": { "code": "200", "message": "Ok" }

}

### 5.4. Resep

#### 5.4.1. Simpan Resep

- **URL:** `{Base URL}/{Service Name}/sjpresep/v3/insert`  
- **Fungsi:** Simpan Resep  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "TGLSJP": "2021-08-05 18:13:11",

  "REFASALSJP": "1202R0010318V000092",

  "POLIRSP": "IPD",

  "KDJNSOBAT": "3",

  "NORESEP": "12346",

  "IDUSERSJP": "USR-01",

  "TGLRSP": "2021-08-05 00:00:00",

  "TGLPELRSP": "2021-08-05 00:00:00",

  "KdDokter": "0",

  "iterasi": "0"

}

> `KDJNSOBAT`: 1\. Obat PRB, 2\. Obat Kronis Blm Stabil, 3\. Obat Kemoterapi `iterasi`: 0\. Non Iterasi, 1\. Iterasi

**Response**

{

  "response": {

    "noSep\_Kunjungan": "1202R0010318V000092",

    "noKartu": "0000648450639",

    "nama": "SITI NAFISAH",

    "faskesAsal": "1202A002",

    "noApotik": "1202A00208210000001",

    "noResep": "12346",

    "tglResep": "2021-08-05",

    "kdJnsObat": "3",

    "byTagRsp": "0",

    "byVerRsp": "0",

    "tglEntry": "2021-08-05"

  },

  "metaData": {

    "code": "200",

    "message": "BERHASIL SIMPAN RESEP DENGAN NOSJP: 1202A00208210000001 No SEP RS sudah dilakukan iterasi sebanyak 1"

  }

}

#### 5.4.2. Hapus Resep

- **URL:** `{Base URL}/{Service Name}/hapusresep`  
- **Fungsi:** Hapus Resep  
- **Method:** `DELETE`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "nosjp": "1202A00201210000032",

  "refasalsjp": "1202R0010121V000325",

  "noresep": "0SI44"

}

**Response**

{ "metaData": { "code": "200", "message": "OK" }, "response": null }

#### 5.4.3. Daftar Resep

- **URL:** `{Base URL}/{Service Name}/daftarresep`  
- **Fungsi:** Daftar Resep  
- **Method:** `POST`  
- **Content-Type:** `Application/x-www-form-urlencoded`

**Request**

{

  "kdppk": "0112A017",

  "KdJnsObat": "0",

  "JnsTgl": "TGLPELSJP",

  "TglMulai": "2019-03-01 08:49:45",

  "TglAkhir": "2019-03-31 06:18:33"

}

> `JnsTgl` format → `TGLPELSJP` atau `TGLRSP`

**Response**

{

  "metaData": { "code": "200", "message": "Ok." },

  "response": {

    "resep": {

      "NORESEP": "01236",

      "NOAPOTIK": "0112A01704190000001",

      "NOSEP\_KUNJUNGAN": "0112R0340418V004961",

      "NOKARTU": "0002338679259",

      "NAMA": "SITI SULASTRI",

      "TGLENTRY": "2019-04-02 11:13:33.000+07:00",

      "TGLRESEP": "2019-03-19 00:00:00.000+07:00",

      "TGLPELRSP": "2019-03-26 00:00:00.000+07:00",

      "BYTAGRSP": "0.00",

      "BYVERRSP": "0.00",

      "KDJNSOBAT": "2",

      "FASKESASAL": "0112R034"

    }

  }

}

### 5.5. SEP

#### 5.5.1. Cari No Kunjungan/SEP

- **URL:** `{Base URL}/{Service Name}/sep/{Parameter 1}`  
- **Fungsi:** Data No Kunjungan/SEP  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan/SEP (19 digit)

{

  "response": {

    "noSep": "1202R0010318V000092",

    "faskesasalresep": "1202R001",

    "nmfaskesasalresep": "RSUP DR. SARDJITO",

    "nokartu": "0000648450639",

    "namapeserta": "SITI NAFISAH",

    "jnskelamin": "P",

    "tgllhr": "1990-10-01",

    "pisat": "4",

    "kdjenispeserta": "21",

    "nmjenispeserta": "PBI (APBN)",

    "kodebu": "00000021",

    "namabu": "PBI (APBN)",

    "tglsep": "2021-08-01",

    "tglplgsep": "2021-08-01",

    "jnspelayanan": "RJTL",

    "nmdiag": "Supervision of normal first pregnancy",

    "poli": "OBGYN",

    "flagprb": "0",

    "namaprb": "",

    "kodedokter": "",

    "namadokter": null

  },

  "metaData": { "code": "200", "message": "OK" }

}

### 5.6. Monitoring

#### 5.6.1. Data Klaim

- **URL:** `{Base URL}/{Service Name}/monitoring/klaim/{parameter 1}/{parameter 2}/{parameter 3}/{parameter 4}`  
- **Fungsi:** Data Klaim  
- **Method:** `GET`  
- **Parameter 1:** Bulan  
- **Parameter 2:** Tahun  
- **Parameter 3:** Jenis Obat (0. Semua, 1\. Obat PRB, 2\. Obat Kronis Blm Stabil, 3\. Obat Kemoterapi)  
- **Parameter 4:** Status (1. Belum diverifikasi, 2\. Sudah Verifikasi)

**Response**

{

  "response": {

    "rekap": {

      "jumlahdata": "2",

      "totalbiayapengajuan": "35646930",

      "totalbiayasetuju": "0",

      "listsep": \[

        {

          "nosepapotek": "1801A00104190000002",

          "nosepaasal": "1801R0010419V000001",

          "nokartu": "0000000000044",

          "namapeserta": "AGUSMA",

          "noresep": "00001",

          "jnsobat": "Obat Kemoterapi",

          "tglpelayanan": "2019-04-04",

          "biayapengajuan": "35646930",

          "biayasetuju": "0"

        },

        {

          "nosepapotek": "1801A00104190000003",

          "nosepaasal": "1801R0010419V000001",

          "nokartu": "0000000000044",

          "namapeserta": "AGUSMA",

          "noresep": "00002",

          "jnsobat": "Obat Kemoterapi",

          "tglpelayanan": "2019-04-04",

          "biayapengajuan": "0",

          "biayasetuju": "0"

        }

      \]

    },

    "metaData": { "code": "200", "message": "Ok" }

  }

}

### 5.7. PRB — Rekap Peserta PRB

#### 5.7.1. Rekap Peserta PRB *(New)*

- **URL:** `{BASE URL}/{Service Name}/Prb/rekappeserta/tahun/{parameter 1}/bulan/{parameter 2}`  
- **Fungsi:** Menyediakan data rekap peserta PRB yang baru dilakukan PRB oleh RS  
- **Method:** `GET`  
- **Parameter 1:** Tahun  
- **Parameter 2:** Bulan

**Response** (contoh, dipotong — struktur tiap item sama)

{

  "response": {

    "list": \[

      {

        "No": 1,

        "NamaPeserta": "ZA\*\*\*\*\*",

        "NomorKaPst": "0002078775922",

        "Alamat": ", KELURAHAN, KECAMATAN, KABUPATEN",

        "TglSRB": "07/02/2025 00:00:00",

        "Diagnosa": "K30",

        "Obat": "Analog Insulin Long Acting inj 100 UI/ml, flexpen 3 ml",

        "DPJP": "Tenaga Medis 11230",

        "AsalFaskes": "RSU SERENAPITA"

      },

      {

        "No": 3,

        "NamaPeserta": "MUHAMMAD AKBAR",

        "NomorKaPst": "0002043779758",

        "Alamat": "PERUM. GRAHA METRO SERANG BLOK C2 NO.11",

        "TglSRB": "11/02/2025 00:00:00",

        "Diagnosa": "I12",

        "Obat": "Amiodaron tab 200 mg",

        "DPJP": "Tenaga Medis 216825",

        "AsalFaskes": "RS MITRA JAMBI"

      }

    \]

  },

  "metaData": { "code": "200", "message": "OK" }

}

**Field per item:** `No`, `NamaPeserta`, `NomorKaPst`, `Alamat`, `TglSRB`, `Diagnosa`, `Obat`, `DPJP`, `AsalFaskes`.

### 6.1. Create Signature (PCare)

Header HTTP yang wajib dicantumkan:

| \# | Nama Header | Nilai (contoh) | Keterangan |
| :---- | :---- | :---- | :---- |
| 1 | `X-cons-id` | `743627386` | Consumer ID dari BPJS Kesehatan |
| 2 | `X-timestamp` | `234234234` | Generated unix-based timestamp |
| 3 | `X-signature` | `DogC5UiQurNcigrBdQ3QN5oYvXeUF5E82I/LHUcI9v0=` | Generated signature dengan pola HMAC-256 |
| 4 | `X-authorization` | `MDkwMzA0MDI6UXdlcnR5MSE6MDk1` | Generated signature dengan pola **Base64** |
| 5 | `user_key` | `d795b04f4a72d74fae727be9da0xxxxx` | user\_key untuk akses webservice |

> **X-authorization** \= kombinasi username & password aplikasi yang di-bridging (PCare), dienkode **Base64 Basic**: `Authorization = Base64(username:password:kdAplikasi)` — contoh `kdAplikasi` \= `095`.

Penjelasan header lainnya, mekanisme Consumer ID / Consumer Secret, formula signature `HMAC-256(consumerID&timestamp : consumerSecret)`, dan seluruh contoh kode (Java, PHP, C\#, VB.Net, Ruby, Python, Cocoa) **identik** dengan [§3.1 Create Signature](#31-create-signature-autentikasi-umum).

### 6.2. Decrypt (PCare)

Isi halaman **identik** dengan [§3.2 How to Decrypt](#32-how-to-decrypt):

- Kompresi service: **Lz-string**  
- Enkripsi: **AES 256 (mode CBC) – SHA256**, key enkripsi \= `consid + conspwd + timestamp request` (concatenate string)  
- Langkah decrypt: (1) Dekripsi AES 256 CBC-SHA256, (2) Dekompresi Lz-string (`decompressFromEncodedURIComponent`)  
- Contoh kode tersedia untuk **Java, PHP, C\#, Python**

## 6\. PCare (FKTP)

Semua service PCare: Format JSON, `Content-Type: application/json; charset=utf-8` (kecuali disebut lain). Autentikasi memakai header standar BPJS (`X-cons-id`, `X-timestamp`, `X-signature`, `user_key`) — lihat [§6.1 Create Signature](#61-create-signature-pcare).

### 6.3. Pendaftaran

#### 6.3.1. Get Pendaftaran by Nomor Urut

- **URL:** `{Base URL}/{Service Name}/pendaftaran/noUrut/{Parameter 1}/tglDaftar/{Parameter 2}`  
- **Fungsi:** Get Data Pendaftaran by Nomor Urut  
- **Method:** `GET`  
- **Parameter 1:** Nomor Urut Pendaftaran  
- **Parameter 2:** Tanggal Pendaftaran

{

  "response": {

    "noUrut": "A1",

    "tgldaftar": "13-08-2015",

    "providerPelayanan": { "kdProvider": "1301U007", "nmProvider": "MAULIDA JUNIAR, dr" },

    "peserta": {

      "noKartu": "0000029247423",

      "nama": "ANDIKA TRI UTARI",

      "hubunganKeluarga": "Peserta",

      "sex": "P",

      "tglLahir": "01-11-1992",

      "tglMulaiAktif": "12-09-2002",

      "tglAkhirBerlaku": "31-12-2050",

      "kdProviderPst": { "kdProvider": "0611U006", "nmProvider": "dr. HESTI WIDYANINGSIH" },

      "kdProviderGigi": { "kdProvider": "0091G002", "nmProvider": "drg. SRIWIDIASTUTI" },

      "jnsKelas": { "kode": "2", "nama": "KELAS II" },

      "jnsPeserta": { "kode": "13", "nama": "PEGAWAI SWASTA" },

      "golDarah": "4",

      "noHP": "",

      "noKTP": "1674010000",

      "aktif": true,

      "ketAktif": "AKTIF",

      "asuransi": {

        "kdAsuransi": "05",

        "nmAsuransi": "PT ASURANSI SINAR MAS",

        "noAsuransi": "056M000045274004792a"

      }

    },

    "poli": { "kdPoli": "001", "nmPoli": "Umum" },

    "keluhan": "",

    "status": "Sudah dilayani",

    "sistole": 0, "diastole": 0,

    "beratBadan": 0, "tinggiBadan": 0,

    "respRate": 0, "heartRate": 0,

    "tkp": { "kdTkp": "10", "nmTkp": "RJTP" }

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.3.2. Get Pendaftaran Provider

- **URL:** `{Base URL}/{Service Name}/pendaftaran/tglDaftar/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Get Data Pendaftaran Provider  
- **Method:** `GET`  
- **Parameter 1:** Tanggal Pendaftaran  
- **Parameter 2:** Row data awal yang akan ditampilkan  
- **Parameter 3:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 1,

    "list": \[

      {

        "noUrut": "A1",

        "tgldaftar": "15-05-2018",

        "providerPelayanan": null,

        "peserta": {

          "noKartu": "0000043678034",

          "nama": "FERRY APRIADI",

          "hubunganKeluarga": null,

          "sex": "L",

          "tglLahir": "05-04-1965",

          "tglMulaiAktif": null, "tglAkhirBerlaku": null,

          "kdProviderPst": null, "kdProviderGigi": null,

          "jnsKelas": null, "jnsPeserta": null,

          "golDarah": null, "noHP": null, "noKTP": null,

          "aktif": false, "ketAktif": null, "asuransi": null

        },

        "poli": { "kdPoli": "001", "nmPoli": "Umum", "poliSakit": true },

        "keluhan": "",

        "kunjSakit": true,

        "status": "Baru",

        "sistole": 0, "diastole": 0,

        "beratBadan": 0, "tinggiBadan": 0,

        "respRate": 0, "heartRate": 0,

        "tkp": { "kdTkp": "10", "nmTkp": "RJTP" }

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.3.3. Add Pendaftaran

- **URL:** `{Base URL}/{Service Name}/pendaftaran`  
- **Fungsi:** Add Data Pendaftaran  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{

  "kdProviderPeserta": "0114A026",

  "tglDaftar": "12-08-2015",

  "noKartu": "0001113569638",

  "kdPoli": "001",

  "keluhan": null,

  "kunjSakit": true,

  "sistole": 0,

  "diastole": 0,

  "beratBadan": 0,

  "tinggiBadan": 0,

  "respRate": 0,

  "lingkarPerut": 0,

  "heartRate": 0,

  "rujukBalik": 0,

  "kdTkp": "10"

}

**Referensi TKP**

"tkp": \[

  { "kdTkp": "10", "nmTkp": "RJTP" },

  { "kdTkp": "20", "nmTkp": "RITP" },

  { "kdTkp": "50", "nmTkp": "Promotif" }

\]

**Response**

{

  "response": { "field": "noUrut", "message": "A1" },

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.3.4. Delete Pendaftaran

- **URL:** `{Base URL}/{Service Name}/pendaftaran/peserta/{Parameter 1}/tglDaftar/{Parameter 2}/noUrut/{Parameter 3}/kdPoli/{Parameter 4}`  
- **Fungsi:** Delete Data Pendaftaran  
- **Method:** `DELETE`  
- **Parameter 1:** Nomor Kartu Peserta  
- **Parameter 2:** Tanggal Pendaftaran  
- **Parameter 3:** Nomor Urut Pendaftaran  
- **Parameter 4:** Kode Poli

{ "response": "", "metaData": { "message": "OK", "code": 200 } }

### 6.4. Kunjungan

 **Referensi TACC (`Ref_TACC`)** — dipakai pada Add/Edit Kunjungan:

| kdTacc | nmTacc | alasanTacc |
| :---- | :---- | :---- |
| \-1 | Tanpa TACC | *(kosong)* |
| 1 | Time | `< 3 Hari`, `>= 3 - 7 Hari`, `>= 7 Hari` |
| 2 | Age | `< 1 Bulan`, `>= 1 Bulan s/d < 12 Bulan`, `>= 1 Tahun s/d < 5 Tahun`, `>= 5 Tahun s/d < 12 Tahun`, `>= 12 Tahun s/d < 55 Tahun`, `>= 55 Tahun` |
| 3 | Complication | Format: `kdDiagnosa + " - " + NamaDiagnosa` (contoh: `A09 - Diarrhoea and gastroenteritis of presumed infectious origin`) |
| 4 | Comorbidity | `< 3 Hari`, `>= 3 - 7 Hari`, `>= 7 Hari` |

#### 6.4.1. Get Rujukan

- **URL:** `{Base URL}/{Service Name}/kunjungan/rujukan/{Parameter 1}`  
- **Fungsi:** Get Data Rujukan  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan

{

  "response": {

    "noRujukan": "0114U1630316Y000003",

    "ppk": {

      "kdPPK": "0114U163",

      "nmPPK": "Klinik Cempaka Putih (JST)",

      "alamat": null,

      "kc": {

        "kdKC": "0901", "nmKC": "JAKARTA PUSAT",

        "alamat": null, "telp": null, "fax": null,

        "dati": { "kdProp": null, "kdDati": "0114", "nmDati": "KOTA JAKARTA PUSAT" },

        "kdKR": { "kdKR": "04", "nmKR": "REGIONAL IV \- JAKARTA", "alamat": null, "telp": null, "fax": null }

      }

    },

    "tglKunjungan": "31-07-2016",

    "poli": { "kdPoli": "UGD", "nmPoli": "Unit Gawat Darurat" },

    "nokaPst": "0001149957551",

    "nmPst": "HANY TJOA",

    "tglLahir": "16-06-1970",

    "pisa": "1",

    "ketPisa": "Peserta",

    "sex": "L",

    "diag1": { "kdDiag": "A01.1", "nmDiag": "Paratyphoid fever A" },

    "diag2": null,

    "diag3": null,

    "catatan": "",

    "dokter": { "kdDokter": "019", "nmDokter": "dr henny" },

    "tacc": { "nmTacc": null, "alasanTacc": null },

    "infoDenda": "Anda memasuki masa denda 45 hari jika melakukan rawat inap di FKRTL mulai tanggal : 01-08-2016 sampai tanggal : 15-09-2016"

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.4.2. Get Riwayat Kunjungan

- **URL:** `{Base URL}/{Service Name}/kunjungan/peserta/{Parameter 1}`  
- **Fungsi:** Get Data Riwayat Kunjungan  
- **Method:** `GET`  
- **Parameter 1:** Nomor kartu peserta

{

  "response": {

    "count": 1,

    "list": \[

      {

        "noKunjungan": "0114A0260815Y000003",

        "tglKunjungan": "25-08-2015",

        "providerPelayanan": { "kdProvider": "0114A026", "nmProvider": "IF RS THAMRIN" },

        "peserta": {

          "noKartu": "0000029247423", "nama": null, "hubunganKeluarga": "Peserta",

          "sex": null, "tglLahir": null, "tglMulaiAktif": null, "tglAkhirBerlaku": null,

          "kdPpkPst": null, "kdPpkGigi": null, "jnsKelas": null, "jnsPeserta": null,

          "golDarah": null, "noHP": null, "noKTP": null, "asuransi": null

        },

        "poli": { "kdPoli": "002", "nmPoli": "Gigi", "poliSakit": true },

        "progProlanis": { "kdProgram": "", "nmProgram": "" },

        "keluhan": "keluhan",

        "diagnosa1": { "kdDiag": "K296", "nmDiag": "Other gastritis", "nonSpesialis": false },

        "diagnosa2": { "kdDiag": null, "nmDiag": null, "nonSpesialis": false },

        "diagnosa3": { "kdDiag": null, "nmDiag": null, "nonSpesialis": false },

        "kesadaran": { "kdSadar": "01", "nmSadar": "Compos mentis" },

        "sistole": 0, "diastole": 0, "beratBadan": 0, "tinggiBadan": 0,

        "respRate": 0, "heartRate": 0,

        "catatan": "catatan",

        "rujukBalik": 0,

        "providerAsalRujuk": { "kdProvider": "", "nmProvider": null },

        "providerRujukLanjut": { "kdProvider": "00010003", "nmProvider": "POLIKLINIK POLRES LANGSA" },

        "pemFisikLain": "",

        "dokter": { "kdDokter": "002", "nmDokter": "Asmaul Husna" },

        "statusPulang": { "kdStatusPulang": "4", "nmStatusPulang": "Rujuk Lanjut" },

        "tkp": { "kdTkp": "10", "nmTkp": "RJTP" },

        "poliRujukInternal": { "kdPoli": null, "nmPoli": null, "poliSakit": true },

        "poliRujukLanjut": { "kdPoli": "TAK", "nmPoli": "TAK", "poliSakit": true },

        "tglPulang": "25-08-2015"

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.4.3. Add Kunjungan *(Update)*

- **URL:** `{Base URL}/{Service Name}/kunjungan`  
- **Fungsi:** Add Data Kunjungan  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request — contoh parameter Rujukan HEMODIALISA**

{

  "noKunjungan": null,

  "noKartu": "0000043678034",

  "tglDaftar": "13-08-2018",

  "kdPoli": null,

  "keluhan": "keluhan",

  "kdSadar": "01",

  "sistole": 0, "diastole": 0,

  "beratBadan": 0, "tinggiBadan": 0,

  "respRate": 0, "heartRate": 0,

  "lingkarPerut": 36,

  "kdStatusPulang": "4",

  "tglPulang": "19-05-2016",

  "kdDokter": "73229",

  "kdDiag1": "A01.0", "kdDiag2": null, "kdDiag3": null,

  "kdPoliRujukInternal": null,

  "rujukLanjut": {

    "tglEstRujuk": "02-10-2018",

    "kdppk": "0116R028",

    "subSpesialis": null,

    "khusus": {

      "kdKhusus": "HDL",

      "kdSubSpesialis": null,

      "catatan": "peserta sudah biasa hemodialisa"

    }

  },

  "kdTacc": 0,

  "alasanTacc": null,

  "anamnesa": "test anamnesa",

  "alergiMakan": "00", "alergiUdara": "00", "alergiObat": "00",

  "kdPrognosa": "01",

  "terapiObat": "test terapi obat",

  "terapiNonObat": "test terapi nonobat",

  "bmhp": "bmhp",

  "suhu": "36,4"

}

**Request — contoh parameter Rujukan Spesialis**

{

  "noKunjungan": null,

  "noKartu": "0000000114759",

  "tglDaftar": "26-03-2022",

  "kdPoli": "002",

  "keluhan": "keluhan",

  "kdSadar": "04",

  "sistole": 80, "diastole": 80,

  "beratBadan": 50, "tinggiBadan": 170,

  "respRate": 80, "heartRate": 80,

  "lingkarPerut": 36,

  "kdStatusPulang": "4",

  "tglPulang": "27-03-2022",

  "kdDokter": "179007",

  "kdDiag1": "O82", "kdDiag2": null, "kdDiag3": null,

  "kdPoliRujukInternal": null,

  "rujukLanjut": {

    "kdppk": "0112R016",

    "tglEstRujuk": "27-03-2022",

    "subSpesialis": { "kdSubSpesialis1": "16", "kdSarana": null },

    "khusus": null

  },

  "kdTacc": \-1,

  "alasanTacc": null,

  "anamnesa": "test anamnesa",

  "alergiMakan": "00", "alergiUdara": "00", "alergiObat": "00",

  "kdPrognosa": "01",

  "terapiObat": "test terapi obat",

  "terapiNonObat": "test terapi nonobat",

  "bmhp": "bmhp",

  "suhu": "36,4"

}

Lihat [Referensi TACC](#reftacc).

**Response**

{

  "response": { "field": "noKunjungan", "message": "0114U1630316Y000001" },

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.4.4. Edit Kunjungan *(Update)*

- **URL:** `{Base URL}/{Service Name}/kunjungan`  
- **Fungsi:** Edit Data Kunjungan  
- **Method:** `PUT`  
- **Content-Type:** `text/plain`

**Request**

{

  "noKunjungan": "011200210322Y000012",

  "noKartu": "0000000114759",

  "keluhan": "keluhan",

  "kdSadar": "03",

  "sistole": 90, "diastole": 90,

  "beratBadan": 50, "tinggiBadan": 170,

  "respRate": 90, "heartRate": 90,

  "lingkarPerut": 36,

  "kdStatusPulang": "4",

  "tglPulang": "27-03-2022",

  "kdDokter": "179007",

  "kdDiag1": "B54", "kdDiag2": null, "kdDiag3": null,

  "kdPoliRujukInternal": null,

  "rujukLanjut": {

    "tglEstRujuk": "27-03-2022",

    "kdppk": "0112R016",

    "subSpesialis": null,

    "khusus": {

      "kdKhusus": "HDL",

      "kdSubSpesialis": null,

      "catatan": "peserta sudah biasa hemodialisa"

    }

  },

  "kdTacc": 1,

  "alasanTacc": "\< 3 Hari",

  "anamnesa": "test anamnesa",

  "alergiMakan": "00", "alergiUdara": "00", "alergiObat": "00",

  "kdPrognosa": "01",

  "terapiObat": "test terapi obat",

  "terapiNonObat": "test terapi nonobat",

  "bmhp": "bmhp",

  "suhu": "36,4"

}

**Response**

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

#### 6.4.5. Delete Kunjungan

- **URL:** `{Base URL}/{Service Name}/kunjungan/{Parameter 1}`  
- **Fungsi:** Delete Data Kunjungan  
- **Method:** `DELETE`  
- **Parameter 1:** Nomor Kunjungan

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

### 6.5. Peserta

#### 6.5.1. Get Peserta

- **URL:** `{Base URL}/{Service Name}/peserta/{Parameter 1}`  
- **Fungsi:** Get Data Peserta  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kartu Peserta

{

  "response": {

    "noKartu": "0000039043765",

    "nama": "SUSIAMINI IMAM SOERADI",

    "hubunganKeluarga": "Peserta",

    "sex": "P",

    "tglLahir": "25-10-1939",

    "tglMulaiAktif": "12-11-2014",

    "tglAkhirBerlaku": "01-01-2050",

    "kdProviderPst": { "kdProvider": "0114U163", "nmProvider": "Klinik Cempaka Putih" },

    "kdProviderGigi": { "kdProvider": null, "nmProvider": null },

    "jnsKelas": { "nama": "KELAS I", "kode": "1" },

    "jnsPeserta": { "nama": "PENERIMA PENSIUN PNS", "kode": "15" },

    "golDarah": "0",

    "noHP": "",

    "noKTP": "",

    "pstProl": "HT",

    "pstPrb": "HT",

    "aktif": true,

    "ketAktif": "AKTIF",

    "asuransi": { "kdAsuransi": null, "nmAsuransi": null, "noAsuransi": null, "cob": false },

    "tunggakan": 0

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.5.2. Get Peserta by Jenis Kartu

- **URL:** `{Base URL}/{Service Name}/peserta/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Get Data Peserta  
- **Method:** `GET`  
- **Parameter 1:** Jenis Kartu — `nik` / `noka`  
- **Parameter 2:** Nomor NIK atau kartu peserta sesuai Parameter 1

{

  "response": {

    "noKartu": "0001261832477",

    "nama": "TRI ARNI",

    "hubunganKeluarga": "Istri",

    "sex": "P",

    "tglLahir": "29-09-1965",

    "tglMulaiAktif": "09-01-2014",

    "tglAkhirBerlaku": "31-12-2050",

    "kdProviderPst": { "kdProvider": "09020107", "nmProvider": "KEL. MANGGARAI SELATAN" },

    "kdProviderGigi": { "kdProvider": null, "nmProvider": null },

    "jnsKelas": { "kode": "3", "nama": "KELAS III" },

    "jnsPeserta": { "kode": "22", "nama": "PBI (APBD)" },

    "golDarah": "0",

    "noHP": "083876592594",

    "noKTP": "3174016909650001",

    "aktif": true,

    "ketAktif": "AKTIF",

    "asuransi": { "kdAsuransi": null, "nmAsuransi": null, "noAsuransi": null },

    "tunggakan": 0

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.6. Obat

#### 6.6.1. Get DPHO

- **URL:** `{Base URL}/{Service Name}/obat/dpho/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Get Data DPHO  
- **Method:** `GET`  
- **Parameter 1:** Kode atau nama DPHO  
- **Parameter 2:** Row data awal yang akan ditampilkan  
- **Parameter 3:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 100,

    "list": \[

      { "kdObat": "130199999", "nmObat": "Kapsul Kosong Kapsul Apt kaps", "sedia": 1 },

      { "kdObat": "130103595", "nmObat": "Canderin 16 mg Dexa tab", "sedia": 16 },

      { "kdObat": "130103594", "nmObat": "Quinin 25 %, 2 ml Kifa amp", "sedia": 1 }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.6.2. Get DPHO by KDPPK *(New)*

- **URL:** `{Base URL}/{Service Name}/dpho/kdppk/{parameter1}/{parameter2}/{parameter3}/{parameter4}`  
- **Fungsi:** Melihat stok obat berdasarkan apotek tujuan yang dipilih  
- **Method:** `GET`  
- **Parameter 1:** Kode PPK Apotek Tujuan  
- **Parameter 2:** Nama Obat  
- **Parameter 3:** Row data awal yang akan ditampilkan  
- **Parameter 4:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 4,

    "list": \[

      { "kdObat": "12250804924", "nmObat": "Akarbose", "sediaan": "tab 100 mg", "stok": 10 },

      { "kdObat": "12250804925", "nmObat": "Akarbose", "sediaan": "tab 50 mg", "stok": 0 },

      { "kdObat": "12250805037", "nmObat": "Indakaterol", "sediaan": "serb ih 150 mcg", "stok": 0 },

      { "kdObat": "12250805038", "nmObat": "Indakaterol", "sediaan": "serb ih 300 mcg", "stok": 0 }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.6.3. Get Obat by Kunjungan

- **URL:** `{Base URL}/{Service Name}/obat/kunjungan/{Parameter 1}`  
- **Fungsi:** Get Data Obat by Kunjungan  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan

{

  "response": {

    "count": 1,

    "list": \[

      {

        "kdObatSK": 38,

        "kdRacikan": "R.01",

        "obat": { "kdObat": "130199999", "nmObat": "Kapsul Kosong Apt Kapsul", "sedia": 0 },

        "signa1": 3,

        "signa2": 1,

        "jmlObat": 10,

        "jmlHari": 3,

        "kekuatan": 2,

        "jmlPermintaan": 0,

        "jmlObatRacikan": 20

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.6.4. Add Obat

- **URL:** `{Base URL}/{Service Name}/obat/kunjungan`  
- **Fungsi:** Add Data Obat  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{

  "kdObatSK": 0,

  "noKunjungan": "1301U0070815Y000004",

  "racikan": true,

  "kdRacikan": null,

  "obatDPHO": true,

  "kdObat": "130199999",

  "signa1": 3,

  "signa2": 1,

  "jmlObat": 10,

  "jmlPermintaan": 2,

  "nmObatNonDPHO": "racikan 1 obat 1"

}

**Response**

{

  "response": \[

    { "field": "kdObatSK", "message": "37" },

    { "field": "kdRacikan", "message": "R.12" }

  \],

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.6.5. Delete Obat

- **URL:** `{Base URL}/{Service Name}/obat/{Parameter 1}/kunjungan/{Parameter 2}`  
- **Fungsi:** Delete Data Obat  
- **Method:** `DELETE`  
- **Parameter 1:** kodeObatSK  
- **Parameter 2:** Nomor Kunjungan

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

### 6.7. Tindakan

#### 6.7.1. Get Tindakan by Kunjungan

- **URL:** `{Base URL}/{Service Name}/tindakan/kunjungan/{Parameter 1}`  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan

{

  "response": {

    "count": 1,

    "list": \[

      {

        "kdTindakanSK": 199,

        "noKunjungan": "1301U0070815Y000005",

        "kdTindakan": "01006",

        "nmTindakan": "Pelayanan KB : Suntik",

        "biaya": 15000,

        "keterangan": "2000",

        "hasil": 0

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.7.2. Get Referensi Tindakan

- **URL:** `{Base URL}/{Service Name}/tindakan/kdTkp/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Method:** `GET`  
- **Parameter 1:** kdTkp → `10`: RJTP, `20`: RITP, `50`: Promotif  
- **Parameter 2:** Row data awal yang akan ditampilkan  
- **Parameter 3:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 212,

    "list": \[

      { "kdTindakan": "02007", "nmTindakan": "Penanganan pendarahan pasca keguguran", "maxTarif": 750000, "withValue": false },

      { "kdTindakan": "02005", "nmTindakan": "Paket persalinan per vaginam normal", "maxTarif": 600000, "withValue": false },

      { "kdTindakan": "02003", "nmTindakan": "Pelayanan tindakan pasca persalinan", "maxTarif": 175000, "withValue": false }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.7.3. Add Tindakan

- **URL:** `{Base URL}/{Service Name}/tindakan`  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{

  "kdTindakanSK": 0,

  "noKunjungan": "1301U0070815Y000004",

  "kdTindakan": "01007",

  "biaya": 0,

  "keterangan": null,

  "hasil": 0

}

**Response**

{

  "response": { "field": "kdTindakanSK", "message": "218" },

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.7.4. Edit Tindakan

- **URL:** `{Base URL}/{Service Name}/tindakan`  
- **Method:** `PUT`  
- **Content-Type:** `text/plain`

**Request**

{

  "kdTindakanSK": 218,

  "noKunjungan": "1301U0070815Y000004",

  "kdTindakan": "01007",

  "biaya": 0,

  "keterangan": null,

  "hasil": 0

}

**Response**

{

  "response": { "field": "kdTindakanSK", "message": "219" },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.7.5. Delete Tindakan

- **URL:** `{Base URL}/{Service Name}/tindakan/{Parameter 1}/kunjungan/{Parameter 2}`  
- **Method:** `DELETE`  
- **Parameter 1:** kdTindakanSK  
- **Parameter 2:** Nomor Kunjungan

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

### 6.8. MCU

**Field objek MCU** (dipakai di Get/Add/Edit): `kdMCU`, `noKunjungan`, `kdProvider`, `tglPelayanan`, `tekananDarahSistole`, `tekananDarahDiastole`, `radiologiFoto`, `darahRutinHemo`, `darahRutinLeu`, `darahRutinErit`, `darahRutinLaju`, `darahRutinHema`, `darahRutinTrom`, `lemakDarahHDL`, `lemakDarahLDL`, `lemakDarahChol`, `lemakDarahTrigli`, `gulaDarahSewaktu`, `gulaDarahPuasa`, `gulaDarahPostPrandial`, `gulaDarahHbA1c`, `fungsiHatiSGOT`, `fungsiHatiSGPT`, `fungsiHatiGamma`, `fungsiHatiProtKual`, `fungsiHatiAlbumin`, `fungsiGinjalCrea`, `fungsiGinjalUreum`, `fungsiGinjalAsam`, `fungsiJantungABI`, `fungsiJantungEKG`, `fungsiJantungEcho`, `funduskopi`, `pemeriksaanLain`, `keterangan`.

#### 6.8.1. Get MCU

- **URL:** `{Base URL}/{Service Name}/MCU/kunjungan/{Parameter 1}`  
- **Method:** `GET`  
- **Parameter 1:** Nomor Kunjungan

{

  "response": {

    "count": 1,

    "list": \[

      {

        "kdMCU": 43,

        "noKunjungan": "0114U1630316Y000003",

        "kdProvider": "0114u163",

        "tglPelayanan": "22-03-2016",

        "tekananDarahSistole": 0, "tekananDarahDiastole": 0,

        "radiologiFoto": null,

        "darahRutinHemo": 0, "darahRutinLeu": 0, "darahRutinErit": 7,

        "darahRutinLaju": 0, "darahRutinHema": 0, "darahRutinTrom": 0,

        "lemakDarahHDL": 0, "lemakDarahLDL": 0, "lemakDarahChol": 0, "lemakDarahTrigli": 0,

        "gulaDarahSewaktu": 0, "gulaDarahPuasa": 0, "gulaDarahPostPrandial": 0, "gulaDarahHbA1c": 0,

        "fungsiHatiSGOT": 0, "fungsiHatiSGPT": 0, "fungsiHatiGamma": 0,

        "fungsiHatiProtKual": 0, "fungsiHatiAlbumin": 0,

        "fungsiGinjalCrea": 0, "fungsiGinjalUreum": 0, "fungsiGinjalAsam": 0,

        "fungsiJantungABI": 0, "fungsiJantungEKG": null, "fungsiJantungEcho": null,

        "funduskopi": null, "pemeriksaanLain": null, "keterangan": null

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.8.2. Add MCU

- **URL:** `{Base URL}/{Service Name}/MCU`  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request:** objek MCU lengkap dengan `"kdMCU": 0` (lihat daftar field di atas).

**Response**

{

  "response": { "field": "kdMCU", "message": "33" },

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.8.3. Edit MCU

- **URL:** `{Base URL}/{Service Name}/MCU`  
- **Method:** `PUT`  
- **Content-Type:** `text/plain`

**Request:** objek MCU lengkap dengan `kdMCU` yang akan diubah (contoh `"kdMCU": 44`).

**Response**

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

#### 6.8.4. Delete MCU

- **URL:** `{Base URL}/{Service Name}/MCU/{Parameter 1}/kunjungan/{Parameter 2}`  
- **Method:** `DELETE`  
- **Parameter 1:** Kode MCU  
- **Parameter 2:** Nomor Kunjungan

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

### 6.9. Diagnosa

#### 6.9.1. Get Diagnosa

- **URL:** `{Base URL}/{Service Name}/diagnosa/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Get Data Diagnosa  
- **Method:** `GET`  
- **Parameter 1:** Kode atau nama diagnosa  
- **Parameter 2:** Row data awal yang akan ditampilkan  
- **Parameter 3:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 33,

    "list": \[

      { "kdDiag": "A001", "nmDiag": "Cholera due to vibrio cholerae 01, biovar eltor", "nonSpesialis": false },

      { "kdDiag": "B001", "nmDiag": "Herpesviral vesicular dermatitis", "nonSpesialis": true }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.10. Dokter

#### 6.10.1. Get Dokter

- **URL:** `{Base URL}/{Service Name}/dokter/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Get Data Dokter  
- **Method:** `GET`  
- **Parameter 1:** Row data awal yang akan ditampilkan  
- **Parameter 2:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 19,

    "list": \[

      { "kdDokter": "001", "nmDokter": "dr..." },

      { "kdDokter": "002", "nmDokter": "dr. Muna Hasnita Harahap" },

      { "kdDokter": "003", "nmDokter": "dr. fauzi" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.11. Kelompok (Prolanis)

**Referensi:**

- `kdKelompok`: `01` Diabetes Melitus, `02` Hipertensi  
- `kdKegiatan`: `01` Senam, `10` Penyuluhan, `11` Penyuluhan dan Senam

#### 6.11.1. Get Club Prolanis

- **URL:** `{Base URL}/{Service Name}/kelompok/club/{Parameter 1}`  
- **Fungsi:** Get Data Club Prolanis  
- **Method:** `GET`  
- **Parameter 1:** Kode Jenis Kelompok → `01`: Diabetes Melitus, `02`: Hipertensi

{

  "response": {

    "count": 2,

    "list": \[

      {

        "clubId": 33,

        "jnsKelompok": { "kdProgram": "01", "nmProgram": "Diabetes Melitus" },

        "tglMulai": "23-08-2015",

        "tglAkhir": null,

        "alamat": "alamat club 1",

        "nama": "Club DM satu",

        "ketua\_noHP": "085720127801",

        "ketua\_nama": "Bambang"

      },

      {

        "clubId": 34,

        "jnsKelompok": { "kdProgram": "01", "nmProgram": "Diabetes Melitus" },

        "tglMulai": "23-08-2015",

        "tglAkhir": null,

        "alamat": "alamat club dm 2",

        "nama": "club DM dua",

        "ketua\_noHP": "085720293132",

        "ketua\_nama": "Susi"

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.11.2. Get Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/kegiatan/{Parameter 1}`  
- **Fungsi:** Get Data Kegiatan Kelompok  
- **Method:** `GET`  
- **Parameter 1:** Bulan, format `dd-mm-yyyy`

{

  "response": {

    "count": 2,

    "list": \[

      {

        "eduId": "16010000003",

        "clubProl": {

          "clubId": 36,

          "jnsKelompok": { "kdProgram": "03", "nmProgram": "Asthma" },

          "tglMulai": "30-01-2016",

          "tglAkhir": null,

          "alamat": "Alamat asma satu",

          "nama": "Asthma satu",

          "ketua\_noHP": "083",

          "ketua\_nama": "ketua"

        },

        "tglPelayanan": "30-01-2016",

        "kegiatan": { "nama": "Senam", "kode": "01" },

        "kelompok": { "nama": "Asthma", "kode": "03" },

        "materi": "senam asthma satu",

        "pembicara": "pembicara asthma satu",

        "lokasi": "lokasi",

        "keterangan": "ket asma",

        "biaya": 30000

      },

      {

        "eduId": "16010000001",

        "clubProl": {

          "clubId": 34,

          "jnsKelompok": { "kdProgram": "01", "nmProgram": "Diabetes Melitus" },

          "tglMulai": "23-08-2015",

          "tglAkhir": null,

          "alamat": "alamat club dm 2",

          "nama": "club DM dua",

          "ketua\_noHP": "085720293132",

          "ketua\_nama": "erna"

        },

        "tglPelayanan": "29-01-2016",

        "kegiatan": { "nama": "Penyuluhan", "kode": "10" },

        "kelompok": { "nama": "Diabetes Melitus", "kode": "01" },

        "materi": "d", "pembicara": "d", "lokasi": "d",

        "keterangan": "", "biaya": 0

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.11.3. Get Peserta Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/peserta/{Parameter 1}`  
- **Fungsi:** Get Data Peserta Kegiatan Kelompok  
- **Method:** `GET`  
- **Parameter 1:** `eduId`

{

  "response": {

    "count": 2,

    "list": \[

      {

        "eduId": "16020000001",

        "peserta": {

          "noKartu": "0001101521158",

          "nama": "MULIANA",

          "hubunganKeluarga": "Peserta",

          "sex": "L",

          "tglLahir": "10-05-1975",

          "tglMulaiAktif": "27-01-1995",

          "tglAkhirBerlaku": "10-05-2075",

          "kdProviderPst": { "kdProvider": "0114U163", "nmProvider": "cemput jst" },

          "kdProviderGigi": { "kdProvider": null, "nmProvider": null },

          "jnsKelas": { "nama": "KELAS II", "kode": "2" },

          "jnsPeserta": { "nama": "TNI ANGKATAN DARAT", "kode": "5" },

          "golDarah": "0", "noHP": null, "noKTP": " ",

          "pstProl": "", "pstPrb": "",

          "aktif": true, "ketAktif": "AKTIF",

          "asuransi": { "kdAsuransi": null, "nmAsuransi": null, "noAsuransi": null, "cob": false },

          "tunggakan": 0

        }

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.11.4. Add Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/kegiatan`  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{

  "eduId": null,

  "clubId": 36,

  "tglPelayanan": "27-03-2016",

  "kdKegiatan": "01",

  "kdKelompok": "03",

  "materi": "materi",

  "pembicara": "pembicara",

  "lokasi": "lokasi",

  "keterangan": "keterangan",

  "biaya": 20000

}

**Response**

{

  "response": { "field": "eduId", "message": "16030000009" },

  "metaData": { "message": "CREATED", "code": 201 }

}

#### 6.11.5. Add Peserta Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/peserta`  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{ "eduId": "16030000009", "noKartu": "0001101615759" }

**Response**

{ "response": null, "metaData": { "message": "CREATED", "code": 201 } }

#### 6.11.6. Delete Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/kegiatan/{Parameter 1}`  
- **Method:** `DELETE`  
- **Parameter 1:** `eduId`

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

#### 6.11.7. Delete Peserta Kegiatan Kelompok

- **URL:** `{Base URL}/{Service Name}/kelompok/peserta/{Parameter 1}/{Parameter 2}`  
- **Method:** `DELETE`  
- **Parameter 1:** `eduId`  
- **Parameter 2:** Nomor Kartu Peserta

{ "response": null, "metaData": { "message": "OK", "code": 200 } }

### 6.12. Kesadaran

#### 6.12.1. Get Kesadaran

- **URL:** `{Base URL}/{Service Name}/kesadaran`  
- **Fungsi:** Get Data Kesadaran  
- **Method:** `GET`

| kdSadar | nmSadar |
| :---- | :---- |
| 01 | Compos mentis |
| 02 | Somnolence |
| 03 | Sopor |
| 04 | Coma |

{

  "response": {

    "count": 4,

    "list": \[

      { "kdSadar": "01", "nmSadar": "Compos mentis" },

      { "kdSadar": "02", "nmSadar": "Somnolence" },

      { "kdSadar": "03", "nmSadar": "Sopor" },

      { "kdSadar": "04", "nmSadar": "Coma" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.13. Poli

#### 6.13.1. Get Poli FKTP

- **URL:** `{Base URL}/{Service Name}/poli/fktp/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Get Data Poli FKTP  
- **Method:** `GET`  
- **Parameter 1:** Row data awal yang akan ditampilkan  
- **Parameter 2:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 2,

    "list": \[

      { "kdPoli": "001", "nmPoli": "Umum", "poliSakit": true },

      { "kdPoli": "003", "nmPoli": "K I A", "poliSakit": true }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.14. Provider

#### 6.14.1. Get Provider Rayonisasi

- **URL:** `{Base URL}/{Service Name}/provider/{Parameter 1}/{Parameter 2}`  
- **Fungsi:** Get Data Provider Rayonisasi  
- **Method:** `GET`  
- **Parameter 1:** Row data awal yang akan ditampilkan  
- **Parameter 2:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 47,

    "list": \[

      { "kdProvider": "0195R001", "nmProvider": "RUMKITBAN SIDOARJO" },

      { "kdProvider": "0195R027", "nmProvider": "RSU AL-Islam HM Mawardi" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.15. Spesialis

#### 6.15.1. Get Referensi Spesialis

- **URL:** `{Base URL}/{Service Name}/spesialis`  
- **Method:** `GET`

{

  "response": {

    "count": 2,

    "list": \[

      { "kdSpesialis": "ANA", "nmSpesialis": "ANAK" },

      { "kdSpesialis": "AND", "nmSpesialis": "ANDROLOGI" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.15.2. Get Referensi Sub Spesialis

- **URL:** `{Base URL}/{Service Name}/spesialis/{Parameter 1}/subspesialis`  
- **Method:** `GET`  
- **Parameter 1:** Kode Spesialis

{

  "response": {

    "count": 2,

    "list": \[

      { "kdSubSpesialis": "26", "nmSubSpesialis": "Anak", "kdPoliRujuk": "ANA" },

      { "kdSubSpesialis": "27", "nmSubSpesialis": "Anak Alergi Imunologi", "kdPoliRujuk": "027" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.15.3. Get Referensi Sarana

- **URL:** `{Base URL}/{Service Name}/spesialis/sarana`  
- **Method:** `GET`

{

  "response": {

    "count": 2,

    "list": \[

      { "kdSarana": "1", "nmSarana": "Rekam Medik" },

      { "kdSarana": "2", "nmSarana": "Laboratorium" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.15.4. Get Referensi Khusus

- **URL:** `{Base URL}/{Service Name}/spesialis/khusus`  
- **Method:** `GET`

| kdKhusus | nmKhusus |
| :---- | :---- |
| HDL | HEMODIALISA |
| THA | THALASEMIA |
| HEM | HEMOFILI |
| IGD | ALIH RAWAT |
| JIW | JIWA |
| KLT | KUSTA |
| PAR | TB-MDR |
| KEM | SARANA KEMOTERAPI |
| RAT | SARANA RADIOTERAPI |
| HIV | HIV-ODHA |

#### 6.15.5. Get Faskes Rujukan Sub Spesialis

- **URL:** `{Base URL}/{Service Name}/spesialis/rujuk/subspesialis/{Parameter 1}/sarana/{Parameter 2}/tglEstRujuk/{Parameter 3}`  
- **Method:** `GET`  
- **Parameter 1:** Kode Sub Spesialis  
- **Parameter 2:** Kode Sarana  
- **Parameter 3:** Tanggal Estimasi Rujuk, format `dd-mm-yyyy`

{

  "response": {

    "count": 36,

    "list": \[

      {

        "kdppk": "0114R049",

        "nmppk": "RSUD CEMPAKA PUTIH",

        "alamatPpk": "JALAN RAWASARI SELATAN NO. 1",

        "telpPpk": "021-4224243",

        "kelas": "D",

        "nmkc": "JAKARTA PUSAT",

        "distance": 951.0729,

        "jadwal": "Senin : 07:30 \- 14:00, 08:00 \- 17:00;14:00 \- 19:00",

        "jmlRujuk": 0, "kapasitas": 0, "persentase": 0

      },

      {

        "kdppk": "0114R052",

        "nmppk": "RSUD KEMAYORAN",

        "alamatPpk": "Jl. Serdang Baru I",

        "telpPpk": "(021) 4251005",

        "kelas": "D",

        "nmkc": "JAKARTA PUSAT",

        "distance": 2505.416,

        "jadwal": "Senin : 07:30 \- 14:00, 08:00 \- 17:00;14:00 \- 19:00",

        "jmlRujuk": 0, "kapasitas": 0, "persentase": 0

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.15.6. Get Faskes Rujukan Khusus (ALIH RAWAT, HEMODIALISA, JIWA, KUSTA, TB-MDR, SARANA KEMOTERAPI, SARANA RADIOTERAPI, HIV-ODHA)

- **URL:** `{Base URL}/{Service Name}/spesialis/rujuk/khusus/{Parameter 1}/noKartu/{Parameter 2}/tglEstRujuk/{Parameter 3}`  
- **Method:** `GET`  
- **Parameter 1:** Kode Khusus — `kdKhusus = ["IGD","HDL","JIW","KLT","PAR","KEM","RAT","HIV"]`  
- **Parameter 2:** Nomor Kartu Peserta  
- **Parameter 3:** Tanggal Estimasi Rujuk, format `dd-mm-yyyy`

**Response:** struktur sama dengan 8.15.5.

#### 6.15.7. Get Faskes Rujukan Khusus THALASEMIA dan HEMOFILI

- **URL:** `{Base URL}/{Service Name}/spesialis/rujuk/khusus/{Parameter 1}/subspesialis/{Parameter 2}/noKartu/{Parameter 3}/tglEstRujuk/{Parameter 4}`  
- **Method:** `GET`  
- **Parameter 1:** Kode Khusus — `kdKhusus = ["THA","HEM"]`  
- **Parameter 2:** Kode Sub Spesialis:

| kdSubSpesialis | nmSubSpesialis |
| :---- | :---- |
| 3 | PENYAKIT DALAM |
| 8 | HEMATOLOGI \- ONKOLOGI MEDIK |
| 26 | ANAK |
| 30 | ANAK HEMATOLOGI ONKOLOGI |

- **Parameter 3:** Nomor Kartu Peserta  
- **Parameter 4:** Tanggal Estimasi Rujuk, format `dd-mm-yyyy`

{

  "response": {

    "count": 2,

    "list": \[

      {

        "kdppk": "0114R049", "nmppk": "RSUD CEMPAKA PUTIH",

        "alamatPpk": "JALAN RAWASARI SELATAN NO. 1", "telpPpk": "021-4224243",

        "kelas": "D", "nmkc": "JAKARTA PUSAT", "distance": 951.0729,

        "jadwal": "Senin : 07:30 \- 14:00, 08:00 \- 17:00;14:00 \- 19:00",

        "jmlRujuk": 0, "kapasitas": 0, "persentase": 0

      },

      {

        "kdppk": "0113R052", "nmppk": "KLINIK HD CIPTA HUSADA 2",

        "alamatPpk": "Jalan Langit-Langit No.12", "telpPpk": "021-4896807",

        "kelas": "D", "nmkc": "JAKARTA TIMUR", "distance": 2012.9943,

        "jadwal": "Senin : 07:30 \- 14:00, 08:00 \- 17:00;14:00 \- 19:00",

        "jmlRujuk": 0, "kapasitas": 0, "persentase": 0

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.16. Status Pulang

#### 6.16.1. Get Status Pulang

- **URL:** `{Base URL}/{Service Name}/statuspulang/rawatInap/{Parameter 1}`  
- **Fungsi:** Get Status Pulang  
- **Method:** `GET`  
- **Parameter 1:** Jika rawat inap maka diisi `true`, sebaliknya `false`

{

  "response": {

    "count": 3,

    "list": \[

      { "kdStatusPulang": "3", "nmStatusPulang": "Berobat Jalan" },

      { "kdStatusPulang": "4", "nmStatusPulang": "Rujuk Lanjut" },

      { "kdStatusPulang": "5", "nmStatusPulang": "Rujuk Internal" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.17. Alergi

#### 6.17.1. Get Alergi *(New)*

- **URL:** `{Base URL}/{Service Name}/alergi/jenis/{parameter 1}`  
- **Fungsi:** Get Data Alergi  
- **Method:** `GET`  
- **Parameter 1:** `01` Makanan, `02` Udara, `03` Obat

**Response (contoh untuk jenis 01 — Makanan)**

| kdAlergi | nmAlergi |
| :---- | :---- |
| 00 | Tidak Ada |
| 01 | Seafood |
| 02 | Gandum |
| 03 | Susu Sapi |
| 04 | Kacang-Kacangan |
| 05 | Makanan Lain |

{

  "response": {

    "list": \[

      { "kdAlergi": "00", "nmAlergi": "Tidak Ada" },

      { "kdAlergi": "01", "nmAlergi": "Seafood" },

      { "kdAlergi": "02", "nmAlergi": "Gandum" },

      { "kdAlergi": "03", "nmAlergi": "Susu Sapi" },

      { "kdAlergi": "04", "nmAlergi": "Kacang-Kacangan" },

      { "kdAlergi": "05", "nmAlergi": "Makanan Lain" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.18. Prognosa

#### 6.18.1. Get Prognosa *(New)*

- **URL:** `{Base URL}/{Service Name}/prognosa`  
- **Fungsi:** Get Data Prognosa  
- **Method:** `GET`

| kdPrognosa | nmPrognosa |
| :---- | :---- |
| 01 | Sanam (Sembuh) |
| 02 | Bonam (Baik) |
| 03 | Malam (Buruk/Jelek) |
| 04 | Dubia Ad Sanam/Bolam (Tidak tentu/Ragu-ragu, Cenderung Sembuh/Baik) |
| 05 | Dubia Ad Malam (Tidak tentu/Ragu-ragu, Cenderung Sembuh/Baik) |

{

  "response": {

    "list": \[

      { "kdPrognosa": "01", "nmPrognosa": "Sanam (Sembuh)" },

      { "kdPrognosa": "02", "nmPrognosa": "Bonam (Baik)" },

      { "kdPrognosa": "03", "nmPrognosa": "Malam (Buruk/Jelek)" },

      { "kdPrognosa": "04", "nmPrognosa": "Dubia Ad Sanam/Bolam (Tidak tentu/Ragu-ragu, Cenderung Sembuh/Baik)" },

      { "kdPrognosa": "05", "nmPrognosa": "Dubia Ad Malam (Tidak tentu/Ragu-ragu, Cenderung Sembuh/Baik)" }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

### 6.19. Skrining

#### 6.19.1. Get Skrining Riwayat Kesehatan by Penyakit *(New)*

- **URL:** `{Base URL}/{Service Name}/skrinning/rekap`  
- **Fungsi:** Mengambil data rekapitulasi hasil Skrining Riwayat Kesehatan per penyakit  
- **Method:** `GET`

{

  "response": {

    "list": \[

      { "nama\_penyakit": "penyakit\_anemia", "beresiko": 131, "tidak\_beresiko": 8881 },

      { "nama\_penyakit": "penyakit\_diabetes\_mellitus", "beresiko": 4842, "tidak\_beresiko": 9239 },

      { "nama\_penyakit": "penyakit\_hepatitis\_b", "beresiko": 746, "tidak\_beresiko": 14596 },

      { "nama\_penyakit": "penyakit\_hepatitis\_c", "beresiko": 389, "tidak\_beresiko": 14953 },

      { "nama\_penyakit": "penyakit\_hipertensi\_stroke\_ischemic\_heart\_disease", "beresiko": 5942, "tidak\_beresiko": 7591 },

      { "nama\_penyakit": "penyakit\_kanker\_paru", "beresiko": 352, "tidak\_beresiko": 6792 },

      { "nama\_penyakit": "penyakit\_kanker\_payudara", "beresiko": 440, "tidak\_beresiko": 9084 },

      { "nama\_penyakit": "penyakit\_kanker\_serviks", "beresiko": 5749, "tidak\_beresiko": 3779 },

      { "nama\_penyakit": "penyakit\_kolorektal", "beresiko": 43, "tidak\_beresiko": 5741 },

      { "nama\_penyakit": "penyakit\_paru\_obstruktif\_kronis", "beresiko": 826, "tidak\_beresiko": 7559 },

      { "nama\_penyakit": "penyakit\_thalasemia", "beresiko": 90, "tidak\_beresiko": 15211 },

      { "nama\_penyakit": "penyakit\_tuberkulosis", "beresiko": 961, "tidak\_beresiko": 14381 }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.19.2. Get Detail Peserta Skrining Riwayat Kesehatan *(New)*

- **URL:** `{Base URL}/{Service Name}/skrinning/peserta/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Mengambil data rekapitulasi Skrining Riwayat Kesehatan per peserta  
- **Method:** `GET`  
- **Parameter 1:** Nomor atau Nama Peserta  
- **Parameter 2:** Row data awal yang akan ditampilkan  
- **Parameter 3:** Limit jumlah data yang akan ditampilkan

{

  "response": {

    "count": 1,

    "list": \[

      {

        "nomor\_peserta": "0000127207697",

        "nama": "A SITI RAHMA SYAHIDAH PUTRI",

        "usia": 17,

        "no\_hp": "08111789265",

        "email": "",

        "status\_penyakit": {

          "anemia": "Tidak Berisiko",

          "hepatitis\_b": "Tidak Berisiko",

          "hepatitis\_c": "Tidak Berisiko",

          "hipertensi\_stroke\_ischemic\_heart\_disease": "Tidak Berisiko",

          "kanker\_paru": "Tidak Mengisi",

          "kanker\_payudara": "Tidak Berisiko",

          "kanker\_serviks": "Berisiko",

          "kolorektal": "Tidak Mengisi",

          "paru\_obstruktif\_kronis": "Tidak Mengisi",

          "penyakit\_diabetes\_mellitus": "Tidak Berisiko",

          "thalasemia": "Tidak Berisiko",

          "tuberkulosis": "Tidak Berisiko"

        }

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.19.3. Get Data Prolanis Diabetes Mellitus *(New)*

- **URL:** `{Base URL}/{Service Name}/skrinning/prolanis/dm/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Mengambil data peserta prolanis DM sejak tahun 2017  
- **Method:** `GET`  
- **Parameter 1:** Nomor atau Nama Peserta  
- **Parameter 2:** Row data awal  
- **Parameter 3:** Limit jumlah data

{

  "response": {

    "count": 1,

    "list": \[

      {

        "nomor\_peserta": "0001222114487",

        "nama": "ABDUL BASIT",

        "usia": 52,

        "jenis\_kelamin": "Laki-laki",

        "diagnosa\_terakhir": "E119;Non-insulin-dependent diabetes mellitus without complications;",

        "status\_prolanis": "Sudah"

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

#### 6.19.4. Get Data Prolanis Hipertensi *(New)*

- **URL:** `{Base URL}/{Service Name}/skrinning/prolanis/ht/{Parameter 1}/{Parameter 2}/{Parameter 3}`  
- **Fungsi:** Mengambil data peserta prolanis HT sejak tahun 2017  
- **Method:** `GET`  
- **Parameter 1:** Nomor atau Nama Peserta  
- **Parameter 2:** Row data awal  
- **Parameter 3:** Limit jumlah data

{

  "response": {

    "count": 1,

    "list": \[

      {

        "nomor\_peserta": "0001222114487",

        "nama": "ABDUL BASIT",

        "usia": 52,

        "jenis\_kelamin": "Laki-laki",

        "diagnosa\_terakhir": "I10;Essential (primary) hypertension;",

        "status\_prolanis": "Sudah"

      }

    \]

  },

  "metaData": { "message": "OK", "code": 200 }

}

## 7\. Antrean FKTP

### 7.1. Antrean FKTP — WS FKTP (Diakses oleh Mobile JKN)

Format JSON. Header umum: `x-token: {token}` , `x-username: {user akses}` (kecuali service Token).

#### 7.1.1. Token

- **URL:** `{BASE_URL}/auth`  
- **Fungsi:** Membuat token  
- **Method:** `GET`  
- **Header:** `x-username: {user akses}` , `x-password: {password akses}`

**Response**

{

  "response": { "token": "1231242353534645645" },

  "metadata": { "message": "Ok", "code": 200 }

}

**Keterangan:** Contoh generate token dapat menggunakan link berikut \[jwt\]: [https://jwt.io/](https://jwt.io/)

#### 7.1.2. Status Antrean

- **URL:** `{BASE_URL}/antrean/status/{kode_poli}/{tanggalperiksa}`  
- **Contoh URL:** `{BASE_URL}/antrean/status/001/2020-01-28`  
- **Fungsi:** Menampilkan status antrean per poli  
- **Method:** `GET`

**Response**

{

  "response": {

    "namapoli": "Poli Umum",

    "totalantrean": "25",

    "sisaantrean": "4",

    "antreanpanggil": "A21",

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal. Selain metadata code 200, agar message pada metadata diisi sesuai dengan kondisi di lapangan.

#### 7.1.3. Ambil Antrean

- **URL:** `{BASE_URL}/antrean`  
- **Fungsi:** Mengambil antrean  
- **Method:** `POST`

**Request**

{

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "kodepoli": "001",

  "tanggalperiksa": "2020-01-28",

  "keluhan": "sakit kepala"

}

**Response**

{

  "response": {

    "nomorantrean": "A12",

    "angkaantrean": "12",

    "namapoli": "Poli Umum",

    "sisaantrean": "4",

    "antreanpanggil": "A8",

    "keterangan": "Apabila antrean terlewat harap mengambil antrean kembali."

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal, `202`: Pasien Baru.

#### 7.1.4. Sisa Antrean

- **URL:** `{BASE_URL}/antrean/sisapeserta/{nomorkartu_jkn}/{kode_poli}/{tanggalperiksa}`  
- **Contoh URL:** `{BASE_URL}/antrean/sisapeserta/00012345678/001/2020-01-28`  
- **Fungsi:** Melihat sisa antrean di hari H pelayanan  
- **Method:** `GET`

**Response**

{

  "response": {

    "nomorantrean": "A20",

    "namapoli": "Poli Umum",

    "sisaantrean": "4",

    "antreanpanggil": "A8",

    "keterangan": ""

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal.

#### 7.1.5. Pasien Baru

- **URL:** `{BASE_URL}/peserta`  
- **Fungsi:** Kirim informasi identitas peserta sebagai pasien baru  
- **Method:** `POST`

**Request**

{

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "nomorkk": "3212345678987654",

  "nama": "sumarsono",

  "jeniskelamin": "L",

  "tanggallahir": "1985-03-01",

  "alamat": "alamat yang muncul merupakan alamat lengkap",

  "kodeprop": "11",

  "namaprop": "Jawa Barat",

  "kodedati2": "0120",

  "namadati2": "Kab. Bandung",

  "kodekec": "1319",

  "namakec": "Soreang",

  "kodekel": "D2105",

  "namakel": "Cingcin",

  "rw": "001",

  "rt": "013"

}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal.

#### 7.1.6. Batal Antrean

- **URL:** `{BASE_URL}/antrean/batal`  
- **Fungsi:** Membatalkan antrean peserta  
- **Method:** `PUT`

**Request**

{

  "nomorkartu": "00012345678",

  "kodepoli": "001",

  "tanggalperiksa": "2020-01-28"

}

**Response**

"metadata": { "code": 200, "message": "OK" }

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal.

#### 7.1.7. Ambil Antrean V2 *(New)*

- **URL:** `{BASE_URL}/antrean`  
- **Fungsi:** Mengambil antrean  
- **Method:** `POST`

**Request**

{

  "nomorkartu": "0000012345678",

  "nik": "3212345678987654",

  "kodepoli": "001",

  "tanggalperiksa": "2020-01-28",

  "keluhan": "sakit kepala",

  "kodedokter": 123456,

  "jampraktek": "08:00-12:00",

  "norm": "654321",

  "nohp": "081234567890"

}

**Response**

{

  "response": {

    "nomorantrean": "A12",

    "angkaantrean": 12,

    "namapoli": "Poli Umum",

    "sisaantrean": "4",

    "antreanpanggil": "A8",

    "keterangan": "Apabila antrean terlewat harap mengambil antrean kembali."

  },

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal, `202`: Pasien Baru.

#### 7.1.8. Status Antrean V2 *(New)*

- **URL:** `{BASE_URL}/antrean/status/{kode_poli}/{tanggalperiksa}`  
- **Contoh URL:** `{BASE_URL}/antrean/status/001/2020-01-28`  
- **Fungsi:** Menampilkan **list** status antrean per poli  
- **Method:** `GET`

**Response**

{

  "response": \[

    {

      "namapoli": "Poli Umum",

      "totalantrean": "25",

      "sisaantrean": 4,

      "antreanpanggil": "A1-21",

      "keterangan": "",

      "kodedokter": 123456,

      "namadokter": "Dr. Ali",

      "jampraktek": "08:00-13:00"

    },

    {

      "namapoli": "Poli Umum",

      "totalantrean": "11",

      "sisaantrean": 1,

      "antreanpanggil": "A2-10",

      "keterangan": "",

      "kodedokter": 123466,

      "namadokter": "Dr. Adi",

      "jampraktek": "08:00-12:00"

    }

  \],

  "metadata": { "message": "Ok", "code": 200 }

}

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal.

#### 7.1.9. Batal Antrean V2 *(New)*

- **URL:** `{BASE_URL}/antrean/batal`  
- **Fungsi:** Membatalkan antrean peserta  
- **Method:** `PUT`

**Request**

{

  "nomorkartu": "00012345678",

  "kodepoli": "001",

  "tanggalperiksa": "2020-01-28",

  "keterangan": "peserta batal hadir"

}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

**Catatan:** Metadata code — `200`: Sukses, `201`: Gagal.

### 7.2. Antrean FKTP — WS BPJS (Diakses oleh sistem FKTP)

Header standar BPJS: `x-cons-id`, `x-timestamp`, `x-signature`, `user_key`. Format JSON.

#### 7.2.1. Referensi Poli *(New)*

- **URL:** `{BASE URL}/{Service Name}/ref/poli/tanggal/{tanggal}`  
- **Fungsi:** Melihat referensi poli  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "metadata": { "code": 1, "message": "OK" },

  "response": {

    "list": \[

      { "namapoli": "POLI UMUM", "nmsubspesialis": "AKUPUNTUR MEDIK", "kdsubspesialis": "AKP", "kodepoli": "001" },

      { "namapoli": "POLI GIGI & MULUT", "kodepoli": "002" }

    \]

  }

}

#### 7.2.2. Referensi Dokter *(New)*

- **URL:** `{BASE URL}/{Service Name}/ref/dokter/kodepoli/{kodepoli}/tanggal/{tanggal}`  
- **Fungsi:** Melihat list dokter per poli  
- **Method:** `GET`  
- **Respon:** perlu dekripsi di sisi client

{

  "metadata": { "code": 1, "message": "OK" },

  "response": {

    "list": \[

      { "namadokter": "drg. Kusumawati Sukadi, Sp.BM", "kodedokter": 700, "jampraktek": "07:00-12:00", "kapasitas": 100 },

      { "namadokter": "Dr. Dr. Noer Rachma, Sp.KFR", "kodedokter": 854, "jampraktek": "12:00-16:00", "kapasitas": 60 }

    \]

  }

}

#### 7.2.3. Tambah Antrean *(New)*

- **URL:** `{BASE URL}/{Service Name}/antrean/add`  
- **Fungsi:** Menambah Antrean  
- **Method:** `POST`

**Request**

{

  "nomorkartu": "00012345678",

  "nik": "3212345678987654",

  "nohp": "085635228888",

  "kodepoli": "ANA",

  "namapoli": "Anak",

  "norm": "123345",

  "tanggalperiksa": "2021-01-28",

  "kodedokter": 12345,

  "namadokter": "Dr. Hendra",

  "jampraktek": "08:00-16:00",

  "nomorantrean": "A-12",

  "angkaantrean": 12,

  "keterangan": ""

}

"nomorkartu"     : {noka pasien BPJS, diisi kosong jika NON JKN}

"nik"            : {nik pasien}

"nohp"           : {no hp pasien}

"kodepoli"       : {memakai kode subspesialis BPJS}

"namapoli"       : {nama poli}

"norm"           : {no rekam medis pasien}

"tanggalperiksa" : {tanggal periksa}

"kodedokter"     : {kode dokter BPJS}

"namadokter"     : {nama dokter}

"jampraktek"     : {jam praktek dokter}

"nomorantrean"   : {nomor antrean pasien}

"angkaantrean"   : {angka antrean}

"keterangan"     : {informasi untuk pasien}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

#### 7.2.4. Update Status / Panggil Antrean *(New)*

- **URL:** `{BASE URL}/{Service Name}/antrean/panggil`  
- **Fungsi:** Update status antrean hadir/tidak hadir  
- **Method:** `POST`

**Request**

{

  "tanggalperiksa": "2024-03-01",

  "kodepoli": "001",

  "nomorkartu": "0000034563234",

  "status": 1,

  "waktu": 1616559330000

}

> `status`: `1` \= Hadir, `2` \= Tidak Hadir. `waktu`: timestamp dalam milisecond.

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

#### 7.2.5. Batal Antrean *(New)*

- **URL:** `{BASE URL}/{Service Name}/antrean/batal`  
- **Fungsi:** Membatalkan antrean pasien  
- **Method:** `POST`

**Request**

{

  "tanggalperiksa": "2024-01-03",

  "kodepoli": "001",

  "nomorkartu": "0000045258563",

  "alasan": "Terjadi perubahan jadwal dokter"

}

**Response**

{ "metadata": { "message": "Ok", "code": 200 } }

## 8\. i-Care JKN

### 8.1. i-Care — Katalog iCare JKN

#### 8.1.1. FKRTL

- **URL:** `{BASE URL}/{Service Name}/api/rs/validate`  
- **Fungsi:** API Data Riwayat Pelayanan  
- **Method:** `POST`  
- **Content-Type:** `application/json`

**Request**

{ "param": "2200009338321", "kodedokter": 11111 }

{ "param": "{nomorkartu}", "kodedokter": {kodedokter} }

**Response**

{

  "response": {

    "url": "https://dvlp.bpjs-kesehatan.go.id/ihs/history?token=e6b610b4-2960-46a3-8420-de879756dce3"

  },

  "metaData": { "code": 200, "message": "Sukses" }

}

#### 8.1.2. FKTP

- **URL:** `{BASE URL}/{Service Name}/api/pcare/validate`  
- **Fungsi:** API Data Riwayat Pelayanan  
- **Method:** `POST`  
- **Content-Type:** `application/json`

**Request**

{ "param": "2200009338321" }

{ "param": "{nomorkartu}" }

**Response**

{

  "response": {

    "url": "https://dvlp.bpjs-kesehatan.go.id/ihs/history?token=e6b610b4-2960-46a3-8420-de879756dce3"

  },

  "metaData": { "code": 200, "message": "Sukses" }

}

### 8.2. Insert Rekam Medis — Pembuatan Medical Record

#### 8.2.1. Insert Medical Record

- **URL:** `{BASE URL}/{Service Name}/eclaim/rekammedis/insert`  
- **Fungsi:** Insert Medical Record  
- **Method:** `POST`  
- **Content-Type:** `text/plain`

**Request**

{

  "request": {

    "noSep": "1111R0010921V014299",

    "jnsPelayanan": "2",

    "bulan": "1",

    "tahun": "2019",

    "dataMR": "H26BDFZDZmDXtKKLdFXZ+N5V2UKc9XDEzawZtVP0ZXDEkCuNATLUjJtC5p/PDA/IVD4f4EhsKoSXwNJasH3ZeX9HU150JOpc... (string terenkripsi, dipotong)"

  }

}

{

  "request": {

    "noSep": "{nomor SEP}",

    "jnsPelayanan": "{jenis pelayanan \= 1\. r.inap 2\. r.jalan}",

    "bulan": "{bulan}",

    "tahun": "{tahun}",

    "dataMR": "{encrypt GZIP}"

  }

}

**Cara generate `dataMR`:**

1. **Compress** menggunakan metode **gZip**  
2. **Encrypt** menggunakan key dengan kombinasi `consid + secretkey + koders`

**Response — Sukses**

{

  "metadata": { "code": "200", "message": "Sukses" },

  "response": null

}

**Response — Gagal**

{

  "metadata": { "code": "201", "message": "Data tidak ditemukan" },

  "response": null

}

### 8.3. Medical Record Format

Format: JSON, `Content-Type: application/json; charset=utf-8`. Struktur mengikuti standar **HL7 FHIR**.

Halaman ini berisi: **Diagram Data**, lalu contoh format tiap resource: **MR Bundle, Composition, Patient, Encounter, MedicationRequest, Practitioner, Organization, Condition, DiagnosticReport, Procedure, Device**.

| Resource | Sumber referensi |
| :---- | :---- |
| Bundle | (gabungan seluruh resource, `resourceType: "Bundle"`, `type: "document"`) |
| Composition | [https://www.hl7.org/fhir/composition.html](https://www.hl7.org/fhir/composition.html) |
| Patient | [https://www.hl7.org/fhir/patient.html](https://www.hl7.org/fhir/patient.html) |
| Encounter | [https://www.hl7.org/fhir/Encounter.html](https://www.hl7.org/fhir/Encounter.html) |
| MedicationRequest | [https://www.hl7.org/fhir/MedicationRequest.html](https://www.hl7.org/fhir/MedicationRequest.html) |
| Practitioner | [https://www.hl7.org/fhir/Practitioner.html](https://www.hl7.org/fhir/Practitioner.html) |
| Organization | [https://www.hl7.org/fhir/Organization.html](https://www.hl7.org/fhir/Organization.html) |
| Condition | [https://www.hl7.org/fhir/Condition.html](https://www.hl7.org/fhir/Condition.html) |
| DiagnosticReport | [https://www.hl7.org/fhir/DiagnosticReport.html](https://www.hl7.org/fhir/DiagnosticReport.html) |
| Procedure | [https://www.hl7.org/fhir/Procedure.html](https://www.hl7.org/fhir/Procedure.html) |
| Device | [https://www.hl7.org/fhir/Device.html](https://www.hl7.org/fhir/Device.html) |

#### 8.3.1. MR Bundle

{

  "resourceType": "Bundle",

  "id": "0901R001-1193709-34-19c94c1a-1b06-4716-a952-6127c45a09a8",

  "meta": { "lastUpdated": "2019-02-28 10:18:25" },

  "identifier": { "system": "sep", "value": "0901R0011218V047118" },

  "type": "document",

  "entry": \[

    {

      "resource": {

        "resourceType": "Composition",

        "id": "0901R001-1193709-34-16f6a17f-f5c7-4f62-b418-f107dc8a89fb",

        "status": "final",

        "type": {

          "coding": \[ { "system": "http://loinc.org", "code": "81218-0" } \],

          "text": "Discharge Summary"

        },

        "subject": {

          "reference": "Patient/0901R001-1193709-34-af125c4b-cd0f-4877-b76a-532a3656da97",

          "display": "NURUL"

        },

        "encounter": { "reference": "Encounter/0901R001-1193709-34-8d887b38-feb9-4edf-b818-c49336448c90" },

        "date": "2018-12-31 17:08:43",

        "author": \[

          {

            "reference": "Practitioner/0901R001-1193709-34-6b72e7ad-4be4-419c-9a21-36119e177c47",

            "display": "Harakiri, dr., SpA(K)"

          }

        \],

        "title": "Discharge Summary",

        "confidentiality": "N",

        "section": \[

          {

            "title": "Reason for admission",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "29299-5", "display": "Reason for visit Narrative" } \] },

            "text": { "status": "additional", "div": "" }

          },

          {

            "title": "Chief complaint",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "10154-3", "display": "Chief complaint Narrative" } \] },

            "text": { "status": "additional", "div": "" }

          },

          {

            "title": "Admission diagnosis",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "42347-5", "display": "Admission diagnosis Narrative" } \] },

            "text": { "status": "additional", "div": "ANEMIA APLASTIK, HEMOROID INTERN," },

            "entry": \[ { "reference": "urn:uuid:541a72a8-df75-4484-ac89-ac4923f03b81" } \]

          },

          {

            "title": "Discharge diagnosis",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "78375-3", "display": "Discharge diagnosis Narrative" } \] },

            "text": { "status": "additional", "div": "Aplastic anaemia, unspecified, ANEMIA APLASTIK, HEMOROID INTERN, Internal haemorrhoids without complication," },

            "entry": \[ { "reference": "urn:uuid:541a72a8-df75-4484-ac89-ac4923f03b81" } \]

          },

          {

            "title": "Plan of care",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "18776-5", "display": "Plan of care" } \] },

            "text": { "status": "additional", "div": "" },

            "mode": "working",

            "entry": \[ { "reference": "MedicationRequest/124a6916-5d84-4b8c-b250-10cefb8e6e86" } \]

          },

          {

            "title": "Known allergies",

            "code": { "coding": \[ { "system": "http://loinc.org", "code": "48765-2", "display": "Allergies and adverse reactions" } \] },

            "text": { "status": "additional", "div": "" },

            "entry": \[ { "reference": "AllergyIntolerance/47600e0f-b6b5-4308-84b5-5dec157f7637" } \]

          }

        \]

      }

    }

  \]

}

#### 8.3.2. Composition

Section yang dicontohkan (indeks `0,1,2,4,5,7`):

| Index | Title | LOINC code |
| :---- | :---- | :---- |
| 0 | Reason for admission | 29299-5 |
| 1 | Chief complaint | 10154-3 |
| 2 | Admission diagnosis | 42347-5 |
| 4 | Medications on Discharge | 75311-1 (Hospital discharge medications Narrative) |
| 5 | Plan of care | 18776-5 |
| 7 | Known allergies | 48765-2 |

{

  "resource": {

    "resourceType": "Composition",

    "id": "0901R001-1196708-1-e4d2ab1d-cb72-484d-87cb-5616882657d9",

    "status": "final",

    "type": { "coding": \[ { "system": "http://loinc.org", "code": "81218-0" } \], "text": "Discharge Summary" },

    "subject": {

      "reference": "Patient/0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c",

      "display": "BASNI"

    },

    "encounter": { "reference": "Encounter/0901R001-1196708-1-ef852407-45aa-43c7-b5e8-98d63b43c182" },

    "date": "2018-08-15 04:21:36",

    "author": \[

      {

        "reference": "Practitioner/0901R001-1196708-1-756a608c-2c33-4199-a773-63df905ac315",

        "display": "R. Aditya Wardhana, dr., SpBP-RE(K)"

      }

    \],

    "title": "Discharge Summary",

    "confidentiality": "N",

    "section": {

      "0": { "title": "Reason for admission", "code": { "coding": \[ { "system": "http://loinc.org", "code": "29299-5", "display": "Reason for visit Narrative" } \] }, "text": { "status": "additional", "div": "" } },

      "1": { "title": "Chief complaint", "code": { "coding": \[ { "system": "http://loinc.org", "code": "10154-3", "display": "Chief complaint Narrative" } \] }, "text": { "status": "additional", "div": "" } },

      "2": { "title": "Admission diagnosis", "code": { "coding": \[ { "system": "http://loinc.org", "code": "42347-5", "display": "Admission diagnosis Narrative" } \] }, "text": { "status": "additional", "div": "LUKA BAKAR 52% TBSA," }, "entry": \[ { "reference": "urn:uuid:541a72a8-df75-4484-ac89-ac4923f03b81" } \] },

      "4": { "title": "Medications on Discharge", "code": { "coding": \[ { "system": "http://loinc.org", "code": "75311-1", "display": "Hospital discharge medications Narrative" } \] }, "text": { "status": "additional", "div": "(CLINDAMYCIN)CLINDAMYCIN CAPSULE 300 MG 10 CAP," }, "mode": "working", "entry": \[ { "reference": "MedicationRequest/0901R001-1196708-1-ef852407-45aa-43c7-b5e8-98d63b43c182" } \] },

      "5": { "title": "Plan of care", "code": { "coding": \[ { "system": "http://loinc.org", "code": "18776-5", "display": "Plan of care" } \] }, "text": { "status": "additional", "div": "" }, "mode": "working", "entry": \[ { "reference": "MedicationRequest/124a6916-5d84-4b8c-b250-10cefb8e6e86" } \] },

      "7": { "title": "Known allergies", "code": { "coding": \[ { "system": "http://loinc.org", "code": "48765-2", "display": "Allergies and adverse reactions" } \] }, "text": { "status": "additional", "div": "" }, "entry": \[ { "reference": "AllergyIntolerance/47600e0f-b6b5-4308-84b5-5dec157f7637" } \] }

    }

  }

}

#### 8.3.3. Patient

{

  "resource": {

    "resourceType": "Patient",

    "id": "0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c",

    "identifier": \[

      { "use": "usual", "type": { "coding": \[ { "system": "http://hl7.org/fhir/v2/0203", "code": "MR" } \] }, "value": "429-83-94", "assigner": { "display": "RSUPN DR CIPTO" } },

      { "use": "official", "type": { "coding": \[ { "system": "http://hl7.org/fhir/v2/0203", "code": "MB" } \] }, "value": "9901887833827", "assigner": { "display": "BPJS KESEHATAN" } },

      { "use": "official", "type": { "coding": \[ { "system": "http://hl7.org/fhir/v2/0203", "code": "NNIDN" } \] }, "value": "3175098905951002", "assigner": { "display": "KEMENDAGRI" } }

    \],

    "active": true,

    "name": \[ { "use": "official", "text": "BASONI" } \],

    "maritalStatus": { "coding": \[ { "system": "http://hl7.org/fhir/v3/MaritalStatus", "code": "U" } \] },

    "telecom": \[

      { "system": "phone", "value": "", "use": "work" },

      { "system": "phone", "value": "021773842888", "use": "mobile" },

      { "system": "phone", "value": "TDK ADA", "use": "home" }

    \],

    "gender": "male",

    "birthDate": "1995-05-15",

    "deceasedBoolean": false,

    "address": \[

      {

        "line": \[ "JL JAYA NO. 119 RT 10000 RW 003" \],

        "city": "", "district": "PULO GADING", "state": "",

        "postalCode": "1311260",

        "text": "JL JAYA NO. 1000 RT 012 RW 003",

        "use": "home", "type": "both"

      }

    \],

    "managingOrganization": {

      "reference": "Organization/0901R001-1196708-1-ebbc9d66-ba73-404c-9f8f-655e2726638e",

      "display": "RSCM"

    }

  }

}

#### 8.3.4. Encounter

{

  "resource": {

    "resourceType": "Encounter",

    "id": "0901R001-1196708-1-ef852407-45aa-43c7-b5e8-98d63b43c182",

    "identifier": \[

      { "system": "http://api.bpjs-kesehatan.go.id:8080/Vclaim-rest/SEP/", "value": "0901R0022818V028012" }

    \],

    "subject": {

      "reference": "Patient/0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c",

      "display": "BASONI",

      "noSep": "0901R0012218V028012"

    },

    "class": { "system": "http://hl7.org/fhir/v3/ActCode", "code": "IMP", "display": "inpatient encounter" },

    "incomingReferral": \[

      {

        "identifier": \[

          { "system": "nomor\_rujukan\_bpjs", "value": "..." },

          { "system": "nomor\_rujukan\_internal\_rs", "value": "..." }

        \]

      }

    \],

    "reason": \[

      { "coding": \[ { "code": "", "display": null, "system": "http://hl7.org/fhir/sid/icd-10" } \], "text": "LUKA BAKAR 52% TBSA" }

    \],

    "diagnosis": \[

      {

        "condition": {

          "reference": "Condition/0901R001-1196708-1-f5fd08a5-a274-4c9e-a2bd-b7dc57fda0e2",

          "role": { "coding": \[ { "system": "http://hl7.org/fhir/diagnosis-role", "code": "DD", "display": "Discharge Diagnosis" } \] },

          "rank": 1

        }

      }

    \],

    "hospitalization": {

      "dischargeDisposition": \[

        { "coding": \[ { "code": "home", "display": "Home", "system": "http://hl7.org/fhir/discharge-disposition" } \] }

      \]

    },

    "period": { "end": "2018-09-13 18:11:00", "start": "2018-08-15 04:21:36" },

    "status": "finished",

    "text": {

      "div": "Admitted to Instalasi Gawat Darurat, Cipto Mangunkusumo Hospital between 15 Agustus 2018 04:21 and 13 September 2018 18:11",

      "status": "generated"

    }

  }

}

> Contoh pada katalog memuat 4 entri `diagnosis` dengan `rank` 1–4, semuanya berperan `DD` (Discharge Diagnosis).

#### 8.3.5. MedicationRequest

{

  "resource": \[

    {

      "resourceType": "MedicationRequest",

      "text": { "div": "TETAGAM P SOLUTION, INJECTION 250 IU/1 ML" },

      "identifier": { "system": "id\_resep\_pulang", "value": "0901R001-1196708-1-e2e4c9b3-fc32-42d5-a693-32a370891560" },

      "subject": {

        "display": "BASONI",

        "reference": "Patient/0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c"

      },

      "intent": "final",

      "medicationCodeableConcept": {

        "coding": \[ { "code": "DRx0006657", "system": "http://rscm.co.id/drug" } \],

        "text": "TETAGAM P SOLUTION, INJECTION 250 IU/1 ML"

      },

      "dosageInstruction": \[

        {

          "doseQuantity": { "code": "AMP", "system": "http://unitsofmeasure.org", "unit": "AMP", "value": "1" },

          "route": { "coding": \[ { "code": "002", "display": "INTRAVENOUS", "system": "http://snomed.info/sct" } \] },

          "timing": { "repeat": { "frequency": "1", "period": 1, "periodUnit": "na" } },

          "additionalInstruction": \[ { "text": "1 kali" } \]

        }

      \],

      "reasonCode": \[ { "coding": \[ { "code": "", "display": "", "system": "" } \], "text": "" } \],

      "requester": {

        "agent": { "display": "Dimas, dr", "reference": "Practitioner/0901R001-1196708-1-5712547b-d49e-4a43-b20a-3f704f07ebc6" },

        "onBehalfOf": { "reference": "Organization/0901R001-1196708-1-d28a2a96-68af-4f94-a050-9d9c094b9066" }

      },

      "meta": { "lastUpdated": "2018-08-15 04:33:25" }

    },

    {

      "resourceType": "MedicationRequest",

      "text": { "div": "ZINC TAB DISPERSIBLE 20 MG" },

      "identifier": { "system": "id\_resep\_pulang", "value": "0901R001-1196708-1-afb5967c-576c-4042-b412-770b21336557" },

      "subject": { "display": "BASONI", "reference": "Patient/0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c" },

      "intent": "final",

      "medicationCodeableConcept": {

        "coding": \[ { "code": "DRx0017609", "system": "http://rscm.co.id/drug" } \],

        "text": "ZINC TAB DISPERSIBLE 20 MG"

      },

      "dosageInstruction": \[

        {

          "doseQuantity": { "code": "TAB", "system": "http://unitsofmeasure.org", "unit": "TAB", "value": "2" },

          "route": { "coding": \[ { "code": "001", "display": "ORAL", "system": "http://snomed.info/sct" } \] },

          "timing": { "repeat": { "frequency": "1", "period": 1, "periodUnit": "d" } },

          "additionalInstruction": \[ { "text": "1 kali per hari" } \]

        }

      \],

      "requester": {

        "agent": { "display": "Lully Kurniawan, drg", "reference": "Practitioner/0901R001-1196708-1-8e4a4653-2565-4eab-9daa-2d9933a9d9ed" },

        "onBehalfOf": { "reference": "Organization/0901R001-1196708-1-0a803fcc-22bd-40c3-b017-f797c288e96f" }

      },

      "meta": { "lastUpdated": "2018-08-18 07:13:42" }

    }

  \]

}

#### 8.3.6. Practitioner

{

  "resource": {

    "resourceType": "Practitioner",

    "id": "0901R001-1196708-1-38b3196f-1adb-4336-af32-987290268ea7",

    "identifier": \[

      { "use": "official", "system": "urn:oid:nomor\_sip", "value": "1.2.01.3173.1834/14022/04.16.1" },

      {

        "use": "official",

        "type": { "coding": \[ { "system": "http://hl7.org/fhir/v2/0203", "code": "NNIDN" } \] },

        "value": "3172055103530001",

        "assigner": { "display": "KEMDAGRI" }

      }

    \],

    "name": \[ { "use": "official", "text": "Suzanna Immanuel, Prof., Dr., dr., SpPK(K)" } \],

    "telecom": \[

      { "system": "phone", "value": "0816-970-112", "use": "work" },

      { "system": "email", "value": "suzanna.immanuel@gmail.com", "use": "work" },

      { "system": "fax", "value": "", "use": "work" },

      { "system": "home", "value": "", "use": "home" }

    \],

    "address": \[

      {

        "use": "home",

        "line": \[ "Jl. Pasir Putih Vii/7 Rt.09/10 Ancol Kec.pademangan Jakut" \],

        "city": null, "postalCode": "64714", "country": null

      }

    \],

    "gender": "female",

    "birthDate": "1953-03-11 00:00:00"

  }

}

#### 8.3.7. Organization

{

  "resource": {

    "resourceType": "Organization",

    "id": "0901R001-1196708-1-672ca120-e0b4-449a-be3a-10a63c3c5519",

    "identifier": \[

      { "use": "official", "system": "urn:oid:bpjs", "value": "0901R001" },

      { "use": "official", "system": "urn:oid:kemkes", "value": "3173014" }

    \],

    "type": \[

      { "coding": \[ { "system": "http://hl7.org/fhir/organization-type", "code": "prov", "display": "Healthcare Provider" } \] }

    \],

    "name": "IGD \- Radiologi",

    "alias": \[ "RSCM" \],

    "telecom": \[ { "system": "phone", "value": "1500-135", "use": "work" } \],

    "address": \[

      {

        "use": "work",

        "text": "Jl. Pangeran Diponegoro No. 71, Kenari, Senen, RW.5, Jakarta Pusat, Daerah Khusus Ibukota Jakarta, 10430, Indonesia",

        "line": \[ "Jl. Pangeran Diponegoro No. 71, Kenari, Senen, RW.5" \],

        "city": "Jakarta Pusat",

        "state": "Daerah Khusus Ibukota Jakarta",

        "postalCode": "10430",

        "country": "IDN"

      }

    \],

    "contact": \[

      {

        "purpose": { "coding": \[ { "system": "http://hl7.org/fhir/contactentity-type", "code": "PATINF" } \] },

        "telecom": \[ { "system": "phone", "value": "1500-135" } \]

      }

    \]

  }

}

#### 8.3.8. Condition

{

  "resource": {

    "resourceType": "Condition",

    "id": "0901R001-1196708-1-f5fd08a5-a274-4c9e-a2bd-b7dc57fda0e2",

    "clinicalStatus": "active",

    "verificationStatus": "confirmed",

    "category": \[

      { "coding": \[ { "system": "http://hl7.org/fhir/condition-category", "code": "encounter-diagnosis", "display": "Encounter Diagnosis" } \] }

    \],

    "code": {

      "coding": \[ { "system": "http://hl7.org/fhir/sid/icd-10", "code": "T31.4", "display": "Burns involving 40-49% of body surface" } \],

      "text": "Burns involving 40-49% of body surface"

    },

    "subject": { "reference": "Patient/0901R001-1196708-1-af272919-8ed1-4aa2-8808-ece97328007c" },

    "onsetDateTime": "2018-08-16 07:47:07"

  }

}

#### 8.3.9. DiagnosticReport

{

  "resource": \[

    {

      "resourceType": "DiagnosticReport",

      "id": "0901R001-1229344-2-acd3b089-2989-4bce-a4e8-fff504997d97",

      "subject": {

        "reference": "Patient/0901R001-1229344-2-6ef979ae-49f9-40e2-a359-d01880075a01",

        "display": "WINO",

        "noSep": "0901R0017718V045116"

      },

      "category": { "coding": { "system": "http://hl7.org/fhir/v2/0074", "code": "RAD", "display": "Radiology" } },

      "status": "final",

      "performer": \[

        {

          "reference": "Organization/0901R001-1229344-2-58238900-03d7-474e-b507-4c9b72d64a09",

          "display": "Radiologi Dan Kedokteran Nuklir"

        }

      \],

      "result": \[

        {

          "resourceType": "Observation",

          "id": "DX00150004994364",

          "status": "final",

          "text": {

            "status": "generated",

            "div": "Teknik: Radiografi toraks dalam proyeksi PA. Deskripsi: Jantung tidak membesar, cardiothoracic ratio \< 50%. Aorta dan mediastinum superior tidak melebar. Trakea relatif di tengah. Kedua hilus tidak menebal. Corakan vaskular kedua paru masih baik. Tidak tampak infiltrat/nodul. Lengkung diafragma dan sinus kostofrenikus normal. Tulang-tulang yang tervisualisasi optimal kesan intak."

          },

          "issued": "2018-12-29 13:03:37",

          "effectiveDateTime": "2018-12-29 12:34:11",

          "code": {

            "coding": { "system": "http://snomed.info/sct", "code": "PROCx000025499", "display": "THORAX" },

            "text": "THORAX"

          },

          "performer": {

            "reference": "Practitioner/0901R001-1229344-2-19ebfac8-4bc3-45f2-90ac-0acbf5c6d717",

            "display": "dr. Benny Zulkarnaien, SpRad (K)."

          },

          "image": \[ { "comment": "", "link": { "reference": "", "display": "" } } \],

          "conclusion": "Tak tampak kelainan radiologis pada jantung dan paru."

        }

      \]

    }

  \]

}

#### 8.3.10. Procedure

{

  "resource": \[

    {

      "resourceType": "Procedure",

      "id": "0901R001-1193709-34-55c8999d-788b-43d8-bbd6-070ef25971ad",

      "text": { "status": "generated", "div": "Generated Narrative with Details" },

      "status": "completed",

      "code": { "coding": \[ { "system": "http://snomed.info/sct", "code": "PROCx000032816", "display": "Triage" } \] },

      "subject": {

        "reference": "Patient/0901R001-1193709-34-af125c4b-cd0f-4877-b76a-532a3656da97",

        "display": "NURUL"

      },

      "context": {

        "reference": "Encounter/0901R001-1193709-34-8d887b38-feb9-4edf-b818-c49336448c90",

        "display": "NURUL encounter on 31 Desember 2018 17:08"

      },

      "performedPeriod": { "start": "2018-12-31 17:08:00", "end": "2018-12-31 17:08:00" },

      "performer": \[

        {

          "role": { "coding": \[ { "system": "http://snomed.info/sct", "code": "310512001", "display": "Medical oncologist" } \] },

          "actor": {

            "reference": "Practitioner/0901R001-1193709-34-cbda45a0-305b-42c1-8a7c-ef6268ec8c0f",

            "display": "Septi Sari Yanti"

          }

        }

      \],

      "reasonCode": \[ { "text": "DiagnosticReport/f201" } \],

      "bodySite": \[ { "coding": \[ { "system": "http://snomed.info/sct", "code": "272676008", "display": "Sphenoid bone" } \] } \],

      "focalDevice": \[

        {

          "action": { "coding": \[ { "system": "http://hl7.org/fhir/device-action", "code": "implanted" } \] },

          "manipulated": { "reference": "Device/example-pacemaker" }

        }

      \],

      "note": \[ { "text": "" } \]

    }

  \]

}

> Contoh kedua pada katalog identik strukturnya dengan kode `PROCx000013190` — display "Administrasi IGD".

#### 8.3.11. Device

{

  "resource": \[

    {

      "resourceType": "Device",

      "id": "0901R001-1180006-12-ddd99da0-3916-446e-8429-207c22738496",

      "text": { "status": "generated", "div": "Generated Narrative with Details ..." },

      "identifier": \[ { "system": "http://acme.com/devices/pacemakers/octane/serial", "value": "MDVx024590" } \],

      "type": { "coding": \[ { "system": "http://acme.com/devices", "code": "MDVx024590", "display": "SKINTACT EASYTAB" } \] },

      "lotNumber": "", "manufacturer": "", "manufactureDate": "", "expirationDate": "", "model": "",

      "patient": { "reference": "Patient/0901R001-1180006-12-f37a5d7f-3d36-4897-952c-49dac09efc71" },

      "contact": \[ { "system": "phone", "value": "ext 4352", "use": "work" } \]

    },

    {

      "resourceType": "Device",

      "id": "0901R001-1180006-12-a620a1d0-3926-4533-90b0-bc002f1d3b47",

      "identifier": \[ { "system": "http://acme.com/devices/pacemakers/octane/serial", "value": "MDVx001160" } \],

      "type": { "coding": \[ { "system": "http://acme.com/devices", "code": "MDVx001160", "display": "PEN NEEDLE 31 GA BD" } \] },

      "lotNumber": "ALKES",

      "manufacturer": "ANUGRAH ARGON MEDICA, PT",

      "manufactureDate": "", "expirationDate": "", "model": "",

      "patient": { "reference": "Patient/0901R001-1180006-12-f37a5d7f-3d36-4897-952c-49dac09efc71" },

      "contact": \[ { "system": "phone", "value": "021 3861271", "use": "work" } \]

    }

  \]

}

### 8.4. Create Signature FKRTL (i-Care)

Header HTTP yang wajib dicantumkan:

| \# | Nama Header | Nilai (contoh) | Keterangan |
| :---- | :---- | :---- | :---- |
| 1 | `X-cons-id` | `743627386` | Consumer ID dari BPJS Kesehatan |
| 2 | `X-timestamp` | `234234234` | Generated unix-based timestamp |
| 3 | `X-signature` | `DogC5UiQurNcigrBdQ3QN5oYvXeUF5E82I/LHUcI9v0=` | Generated signature dengan pola HMAC-256 |
| 4 | `user_key` | `d795b04f4a72d74fae727be9da0xxxxx` | user\_key untuk akses webservice |

Penjelasan header, mekanisme Consumer ID / Consumer Secret, formula signature, dan seluruh contoh kode (Java, PHP, C\#, VB.Net, Ruby, Python, Cocoa) **identik** dengan [§3.1 Create Signature](#31-create-signature-autentikasi-umum).

### 8.5. Create Signature FKTP (i-Care)

Header HTTP yang wajib dicantumkan:

| \# | Nama Header | Nilai (contoh) | Keterangan |
| :---- | :---- | :---- | :---- |
| 1 | `X-cons-id` | `743627386` | Consumer ID dari BPJS Kesehatan |
| 2 | `X-timestamp` | `234234234` | Generated unix-based timestamp |
| 3 | `X-signature` | `DogC5UiQurNcigrBdQ3QN5oYvXeUF5E82I/LHUcI9v0=` | Generated signature dengan pola HMAC-256 |
| 4 | `X-authorization` | `MDkwMzA0MDI6UXdlcnR5MSE6MDk1` | Generated signature dengan pola **Base64** |
| 5 | `user_key` | `d795b04f4a72d74fae727be9da0xxxxx` | user\_key untuk akses webservice |

**Perbedaan dengan FKRTL:** adanya header **`X-authorization`**.

> **X-authorization** merupakan kombinasi dari username dan password dari aplikasi yang akan di-bridging (**PCare**). Untuk menghasilkan enkripsi dari authorization dapat menggunakan pola **Base64 Basic**.  
>   
> username     : usernamePcare  
>   
> password     : passwordPcare  
>   
> kdAplikasi   : 095  
>   
> Authorization: Base64(username:password:kdAplikasi)

Penjelasan header lainnya, mekanisme Consumer ID / Consumer Secret, formula signature, dan seluruh contoh kode (Java, PHP, C\#, VB.Net, Ruby, Python, Cocoa) **identik** dengan [§3.1 Create Signature](#31-create-signature-autentikasi-umum).

### 8.6. Decrypt (i-Care)

Isi halaman **identik** dengan [§3.2 How to Decrypt](#32-how-to-decrypt):

- Kompresi service: **Lz-string**  
- Enkripsi: **AES 256 (mode CBC) – SHA256**, key enkripsi \= `consid + conspwd + timestamp request` (concatenate string)  
- Langkah decrypt: (1) Dekripsi AES 256 CBC-SHA256, (2) Dekompresi Lz-string (`decompressFromEncodedURIComponent`)  
- Contoh kode tersedia untuk **Java, PHP, C\#, Python**

### 8.7. Help (i-Care)

#### Overview

Header HTTP yang wajib dicantumkan pada hampir setiap pemanggilan web service i-Care:

| \# | Nama Header | Nilai (contoh) | Keterangan |
| :---- | :---- | :---- | :---- |
| 1 | `X-cons-id` | `743627386` | Consumer ID dari BPJS Kesehatan |
| 2 | `X-timestamp` | `234234234` | Generated unix-based timestamp |
| 3 | `X-signature` | `DogC5UiQurNcigrBdQ3QN5oYvXeUF5E82I/LHUcI9v0=` | Generated signature dengan pola HMAC-256 |

Penjelasan tiap header, mekanisme Consumer ID / Consumer Secret, dan formula signature **identik** dengan [Create Signature VClaim (§3.1)](#31-create-signature-autentikasi-umum) — termasuk contoh kode Java, PHP, C\#, VB.Net, Ruby, Python, dan Cocoa.

> Perbedaan: pada halaman Help i-Care hanya tercantum 3 header (tanpa `user_key`).

#### Contoh Pembuatan Kompresi GZip

Java import java.io.ByteArrayOutputStream;

import java.io.IOException;

import java.util.zip.GZIPOutputStream;

public class Main {

    public static String compress(String str) throws IOException {

        if (str \== null || str.length() \== 0\) {

            return str;

        }

        ByteArrayOutputStream out \= new ByteArrayOutputStream();

        GZIPOutputStream gzip \= new GZIPOutputStream(out);

        gzip.write(str.getBytes());

        gzip.close();

        return out.toString("ISO-8859-1");

    }

}

PHP \<?php

$compressed \= gzcompress('Compress me', 9);

echo $compressed;

?\>

C\# string inputStr \= "Hello world\!";

byte\[\] inputBytes \= Encoding.UTF8.GetBytes(inputStr);

using (var outputStream \= new MemoryStream())

{

    using (var gZipStream \= new GZipStream(outputStream, CompressionMode.Compress))

        gZipStream.Write(inputBytes, 0, inputBytes.Length);

    var outputBytes \= outputStream.ToArray();

    var outputbase64 \= Convert.ToBase64String(outputBytes);

    Console.WriteLine(outputbase64);

    Console.ReadLine();

}

VB.Net Public Function CompressGZip(input As String, Optional encoding As Encoding \= Nothing) As Byte()

    encoding \= If(encoding, Encoding.Unicode)

    Dim bytes As Byte() \= encoding.GetBytes(input)

    Using stream As New MemoryStream()

        Using zipStream As New GZipStream(stream, CompressionMode.Compress)

            zipStream.Write(bytes, 0, bytes.Length)

            Return stream.ToArray()

        End Using

    End Using

End Function

Python import gzip

s\_in \= b"Lots of content here"

s\_out \= gzip.compress(s\_in)

#### Contoh Pembuatan Enkripsi AES

Key enkripsi \= `consid + secretkey + kodefaskes` (concatenate string), AES-256-CBC dengan hash SHA-256 (IV \= 16 byte pertama dari hash).

Java / C\# / VB.Net (pola sama) public string Encrypt(string consid, string conspwd, string kodefaskes, string data)

{

    string key \= consid \+ secretkey \+ kodefaskes;

    string encData \= null;

    byte\[\]\[\] keys \= GetHashKeys(key);

    try

    {

        encData \= EncryptStringToBytes\_Aes(data, keys\[0\], keys\[1\]);

    }

    catch (CryptographicException) { }

    catch (ArgumentNullException) { }

    return encData;

}

PHP \<?php

$encrypt\_method \= 'AES-256-CBC';

$encrypt\_key \= 'considsecretkeykodefaskes'; // gabungan consid \+ secretkey \+ kodefaskes

// hash

$key\_hash \= hex2bin(hash('sha256', $encrypt\_key));

// iv \- encrypt method AES-256-CBC expects 16 bytes \- else you will get a warning

$iv \= substr(hex2bin(hash('sha256', $encrypt\_key)), 0, 16);

// Data to encrypt

$data \= "Sample Text";

$encrypted\_data \= openssl\_encrypt($data, $encrypt\_method, $key\_hash, 0, $iv);

echo "Encrypted Text: " . $encrypted\_data;

?\>

Python import hashlib

from Crypto.Cipher import AES

from Crypto.Util.Padding import pad, unpad

import base64

text \= "Sample Text"

key \= "considsecretkeykodefaskes"  \# consid \+ secretkey \+ kodefaskes

mode \= AES.MODE\_CBC

key\_hash \= hashlib.sha256(key.encode('utf-8')).digest()

\# encrypt

encryptor \= AES.new(key\_hash\[0:32\], mode, IV=key\_hash\[0:16\])

ciphertext \= encryptor.encrypt(pad(text.encode("utf-8"), AES.block\_size))

print(base64.b64encode(ciphertext).decode('utf-8'))  
