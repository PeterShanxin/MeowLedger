"""Add one invented entry with a receipt picture to the probe's sample month."""
from pathlib import Path
p = Path("tests/system/Probe.java")
s = p.read_text()
mark = '    add("kind", "income", "account", "qa-a", "amount", "2800"'
assert s.count(mark) == 1
s = s.replace(mark, '''    android.graphics.Bitmap noise = android.graphics.Bitmap.createBitmap(160, 160, android.graphics.Bitmap.Config.ARGB_8888);
    java.util.Random random = new java.util.Random(7);
    for (int x = 0; x < 160; x++)
      for (int y = 0; y < 160; y++) noise.setPixel(x, y, 0xff000000 | random.nextInt(0x1000000));
    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
    noise.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, bytes);
    add("kind", "expense", "id", "qa-pic", "account", "qa-a", "amount", "1.00", "category", "购物", "note", "收据",
        "day", java.time.LocalDate.now().toString(),
        "pic", "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(bytes.toByteArray()));
''' + mark)
p.write_text(s)
