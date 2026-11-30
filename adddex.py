import sys
import zipfile

src, dex, dst = sys.argv[1], sys.argv[2], sys.argv[3]

zin = zipfile.ZipFile(src, "r")
zout = zipfile.ZipFile(dst, "w")
for it in zin.infolist():
    data = zin.read(it.filename)
    if it.filename == "resources.arsc":
        ct = zipfile.ZIP_STORED
    else:
        ct = zipfile.ZIP_DEFLATED
    zout.writestr(it.filename, data, compress_type=ct)
zin.close()
zout.write(dex, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
zout.close()
print("dex added ->", dst)
