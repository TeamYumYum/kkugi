"""Offline E5 export. This tool is never imported by the inference server."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--model', type=Path, required=True)
    parser.add_argument('--index', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    import torch
    from transformers import AutoModel, AutoTokenizer

    provenance = json.loads((args.model / 'provenance.json').read_bytes())
    assert provenance['model'] == 'intfloat/multilingual-e5-small'
    assert provenance['revision'] == '614241f622f53c4eeff9890bdc4f31cfecc418b3'
    for item in provenance['files']:
        assert hashlib.sha256((args.model / item['file']).read_bytes()).hexdigest() == item['sha256']
    index = json.loads((args.index / 'manifest.json').read_bytes())
    for name, expected in index['files'].items():
        assert hashlib.sha256((args.index / name).read_bytes()).hexdigest() == expected
    assert index['model'] == provenance['model'] and index['revision'] == provenance['revision']
    torch.set_num_threads(8)
    model = AutoModel.from_pretrained(args.model, local_files_only=True,
                                     attn_implementation='eager').eval()

    class Exportable(torch.nn.Module):
        def __init__(self):
            super().__init__()
            self.encoder = model

        def forward(self, input_ids, attention_mask):
            states = self.encoder(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
            mask = attention_mask.unsqueeze(-1)
            return torch.nn.functional.normalize((states * mask).sum(1) / mask.sum(1), dim=1)

    args.output.mkdir(parents=True, exist_ok=True)
    tokenizer = AutoTokenizer.from_pretrained(args.model, local_files_only=True)
    sample = tokenizer('query: 실제 섭취량을 계산해 주세요.', return_tensors='pt')
    with torch.inference_mode():
        torch.onnx.export(Exportable(), (sample['input_ids'], sample['attention_mask']),
            str(args.output / 'encoder.onnx'), dynamo=False, opset_version=17,
            input_names=['input_ids', 'attention_mask'], output_names=['embedding'],
            dynamic_axes={'input_ids': {0: 'batch', 1: 'sequence'},
                          'attention_mask': {0: 'batch', 1: 'sequence'}, 'embedding': {0: 'batch'}})
    for name, source in [('tokenizer.json', args.model), ('chunks.json', args.index), ('vectors.npy', args.index)]:
        shutil.copyfile(source / name, args.output / name)
    names = ('encoder.onnx', 'tokenizer.json', 'chunks.json', 'vectors.npy')
    manifest = dict(model=provenance['model'], revision=provenance['revision'],
                    pooling='masked-mean-l2', dimension=384, limit=512, query_prefix='query: ',
                    source_index_sha256=hashlib.sha256((args.index / 'manifest.json').read_bytes()).hexdigest(),
                    files={n: hashlib.sha256((args.output / n).read_bytes()).hexdigest() for n in names})
    (args.output / 'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf8')
    print(json.dumps(manifest))


if __name__ == '__main__':
    main()
