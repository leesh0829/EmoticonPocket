import json,tempfile,unittest
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from release_assets import build_assets

class ReleaseAssetsTest(unittest.TestCase):
    def fixture(self,root):
        apk=root/'app-release.apk';apk.write_bytes(b'fake-package-fixture')
        metadata={'applicationId':'app.conpocket','elements':[{'outputFile':apk.name,'versionCode':14,'versionName':'0.14'}]}
        return apk,metadata
    def test_manifest_matches_uploaded_file_bytes_version_and_repository(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory);apk,metadata=self.fixture(root)
            result=build_assets(apk,metadata,'v0.14','leesh0829/EmoticonPocket',root/'release')
            self.assertEqual(14,result['versionCode']);self.assertEqual('0.14',result['versionName'])
            self.assertEqual(20,result['size'])
            self.assertEqual('https://github.com/leesh0829/EmoticonPocket/releases/download/v0.14/EmoticonPocket-0.14.apk',result['apkUrl'])
            self.assertEqual(result,json.loads((root/'release/update.json').read_text()))
            self.assertEqual(apk.read_bytes(),(root/'release/EmoticonPocket-0.14.apk').read_bytes())
    def test_tag_and_package_mismatch_and_unsigned_output_are_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory);apk,metadata=self.fixture(root)
            with self.assertRaises(ValueError):build_assets(apk,metadata,'v0.15','leesh0829/EmoticonPocket',root/'out')
            metadata['applicationId']='other.application'
            with self.assertRaises(ValueError):build_assets(apk,metadata,'v0.14','leesh0829/EmoticonPocket',root/'out')
            apk=root/'app-release-unsigned.apk';apk.write_bytes(b'unsigned')
            metadata['applicationId']='app.conpocket';metadata['elements'][0]['outputFile']=apk.name
            with self.assertRaises(ValueError):build_assets(apk,metadata,'v0.14','leesh0829/EmoticonPocket',root/'out')
